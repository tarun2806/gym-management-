package com.gympro.api.payments;

import com.gympro.api.auth.OrgContextService;
import com.gympro.api.model.Member;
import com.gympro.api.model.OrganizationMembership;
import com.gympro.api.model.Payment;
import com.gympro.api.repository.MemberRepository;
import com.gympro.api.repository.PaymentRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Member-payment records. Razorpay order/verify/webhook endpoints live in
 * PaymentGatewayController — this controller handles manual/offline payments
 * recorded by staff.
 */
@RestController
@RequestMapping("/api/payments")
public class PaymentController {

    private static final List<String> PAYMENT_STATUSES =
            List.of("completed", "pending", "failed", "refunded");
    private static final List<String> PAYMENT_METHODS =
            List.of("cash", "upi", "card", "bank_transfer", "online", "other");

    private final PaymentRepository paymentRepository;
    private final MemberRepository memberRepository;
    private final OrgContextService orgContext;

    public PaymentController(PaymentRepository paymentRepository,
                             MemberRepository memberRepository,
                             OrgContextService orgContext) {
        this.paymentRepository = paymentRepository;
        this.memberRepository = memberRepository;
        this.orgContext = orgContext;
    }

    @GetMapping
    public List<Payment> list(@RequestHeader("X-Org-Id") String orgId,
                              @RequestParam(defaultValue = "0") int page,
                              @RequestParam(defaultValue = "20") int size) {
        OrganizationMembership m = orgContext.requireFinance(orgId);
        String branch = orgContext.readBranchScope(m);
        // Branch scoping in the query, before pagination (see AttendanceController).
        PageRequest pr = PageRequest.of(page, size, Sort.by("createdAt").descending());
        return (branch != null
                ? paymentRepository.findByOrganizationIdAndBranchIdOrderByCreatedAtDesc(orgId, branch, pr)
                : paymentRepository.findByOrganizationIdOrderByCreatedAtDesc(orgId, pr))
                .getContent();
    }

    @GetMapping("/{id}")
    public Payment get(@RequestHeader("X-Org-Id") String orgId, @PathVariable String id) {
        OrganizationMembership m = orgContext.requireFinance(orgId);
        return paymentRepository.findById(id)
                .filter(p -> p.getOrganizationId().equals(orgId))
                .filter(p -> orgContext.canSeeBranch(m, p.getBranchId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    @PostMapping
    @Transactional
    public Payment create(@RequestHeader("X-Org-Id") String orgId,
                          @RequestHeader(value = "Idempotency-Key", required = false) String idemHeader,
                          @RequestBody Map<String, Object> body) {
        OrganizationMembership m = orgContext.requireRole(orgId,
                "org_owner", "org_admin", "branch_manager", "staff");
        String memberId = str(body, "member_id");
        if (memberId != null && !memberId.isBlank()) {
            memberRepository.findById(memberId)
                    .filter(mm -> mm.getOrganizationId().equals(orgId))
                    .orElseThrow(() -> new ResponseStatusException(
                            HttpStatus.BAD_REQUEST, "member does not belong to this organization"));
        }
        String status = strOr(body, "status", "completed");
        if (!PAYMENT_STATUSES.contains(status)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "invalid payment status");
        }
        String method = strOr(body, "payment_method", "cash");
        if (!PAYMENT_METHODS.contains(method)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "invalid payment method");
        }

        // Idempotent replay: same key + same payload returns the stored
        // payment; same key + different payload is a conflict. The unique
        // (organization_id, idempotency_key) index makes concurrent creates
        // safe — the loser re-reads the winner's row.
        String idemKey = idemHeader != null && !idemHeader.isBlank()
                ? idemHeader : str(body, "idempotency_key");
        String requestHash = idemKey != null ? payloadHash(body) : null;
        if (idemKey != null) {
            var existing = paymentRepository
                    .findByOrganizationIdAndIdempotencyKey(orgId, idemKey);
            if (existing.isPresent()) {
                Payment e = existing.get();
                if (!requestHash.equals(e.getRequestHash())) {
                    throw new ResponseStatusException(HttpStatus.CONFLICT,
                            "idempotency key already used with a different payload");
                }
                return e;
            }
        }

        // Duplicate-submission guard: a pending payment for the same
        // member+plan is returned instead of creating another row. Applies
        // only to pending records — completed payments never block new ones.
        String planId = str(body, "plan_id");
        if ("pending".equals(status) && memberId != null && !memberId.isBlank()
                && planId != null && !planId.isBlank()) {
            var dup = paymentRepository.findPendingForMemberPlan(orgId, memberId, planId);
            if (!dup.isEmpty()) return dup.get(0);
        }

        Payment p = new Payment();
        p.setId(UUID.randomUUID().toString());
        p.setOrganizationId(orgId);
        p.setBranchId(orgContext.resolveBranchId(orgId, m, body.get("branch_id")));
        p.setMemberId(memberId);
        p.setAmount(amount(body));
        p.setType(strOr(body, "type", "membership"));
        p.setStatus(status);
        p.setPaymentMethod(method);
        p.setTransactionRef(str(body, "transaction_ref"));
        p.setRecordedBy(m.getUserId());
        p.setIdempotencyKey(idemKey);
        p.setRequestHash(requestHash);
        p.setNote(str(body, "note"));
        p.setPlanId(planId);
        p.setPlanName(str(body, "plan_name"));
        p.setPeriodStart(date(body, "period_start"));
        p.setPeriodEnd(date(body, "period_end"));
        p.setCreatedAt(Instant.now());
        if (p.getAmount() == null || p.getAmount().signum() <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "amount must be positive");
        }
        try {
            return paymentRepository.save(p);
        } catch (DataIntegrityViolationException dup) {
            if (idemKey == null) throw dup;
            return paymentRepository
                    .findByOrganizationIdAndIdempotencyKey(orgId, idemKey)
                    .orElseThrow(() -> dup);
        }
    }

    /** Stable fingerprint of the financial payload for idempotency checks. */
    private static String payloadHash(Map<String, Object> b) {
        String canonical = String.join("|",
                String.valueOf(b.get("member_id")),
                String.valueOf(b.get("amount")),
                String.valueOf(b.get("type")),
                String.valueOf(b.get("status")),
                String.valueOf(b.get("payment_method")),
                String.valueOf(b.get("transaction_ref")),
                String.valueOf(b.get("plan_id")),
                String.valueOf(b.get("period_start")),
                String.valueOf(b.get("period_end")));
        try {
            byte[] d = MessageDigest.getInstance("SHA-256")
                    .digest(canonical.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(64);
            for (byte x : d) sb.append(String.format("%02x", x));
            return sb.toString();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** Status transitions are restricted — members/staff cannot mark arbitrary states. */
    @PatchMapping("/{id}/status")
    public Payment updateStatus(@RequestHeader("X-Org-Id") String orgId,
                                @PathVariable String id,
                                @RequestBody Map<String, Object> body) {
        OrganizationMembership m = orgContext.requireRole(orgId, "org_owner", "org_admin");
        Payment p = paymentRepository.findById(id)
                .filter(x -> x.getOrganizationId().equals(orgId))
                .filter(x -> orgContext.canSeeBranch(m, x.getBranchId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        String status = str(body, "status");
        if (status == null || !PAYMENT_STATUSES.contains(status)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "invalid status");
        }
        p.setStatus(status);
        return paymentRepository.save(p);
    }

    private static String str(Map<String, Object> b, String k) {
        Object v = b.get(k);
        return v != null ? v.toString() : null;
    }

    private static String strOr(Map<String, Object> b, String k, String def) {
        String v = str(b, k);
        return v != null && !v.isBlank() ? v : def;
    }

    private static BigDecimal amount(Map<String, Object> b) {
        Object v = b.get("amount");
        if (v == null) return null;
        try {
            return new BigDecimal(v.toString());
        } catch (NumberFormatException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "invalid amount");
        }
    }

    private static LocalDate date(Map<String, Object> b, String k) {
        String v = str(b, k);
        if (v == null || v.isBlank()) return null;
        try {
            return LocalDate.parse(v);
        } catch (java.time.format.DateTimeParseException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "invalid date: " + k);
        }
    }
}
