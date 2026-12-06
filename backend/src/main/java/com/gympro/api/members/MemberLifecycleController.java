package com.gympro.api.members;

import com.gympro.api.auth.OrgContextService;
import com.gympro.api.model.Member;
import com.gympro.api.model.MemberSubscription;
import com.gympro.api.model.MembershipPlan;
import com.gympro.api.model.OrganizationMembership;
import com.gympro.api.model.Payment;
import com.gympro.api.repository.MemberRepository;
import com.gympro.api.repository.MemberSubscriptionRepository;
import com.gympro.api.repository.MembershipPlanRepository;
import com.gympro.api.repository.PaymentRepository;
import com.gympro.api.repository.SystemLogRepository;
import com.gympro.api.model.SystemLog;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Owner/staff side of the membership lifecycle: assisted purchase + payment
 * recording, pending-payment verification (cash/QR), suspension and
 * reactivation. Every endpoint is organization-scoped; financial writes are
 * restricted to finance roles.
 */
@RestController
@RequestMapping("/api")
public class MemberLifecycleController {

    private static final List<String> OFFLINE_METHODS = List.of("cash", "qr", "upi", "other");

    private final MemberRepository memberRepository;
    private final MemberSubscriptionRepository subscriptionRepository;
    private final MembershipPlanRepository planRepository;
    private final PaymentRepository paymentRepository;
    private final OrgContextService orgContext;
    private final MemberLifecycleService lifecycle;
    private final SystemLogRepository logRepo;

    public MemberLifecycleController(MemberRepository memberRepository,
                                     MemberSubscriptionRepository subscriptionRepository,
                                     MembershipPlanRepository planRepository,
                                     PaymentRepository paymentRepository,
                                     OrgContextService orgContext,
                                     MemberLifecycleService lifecycle,
                                     SystemLogRepository logRepo) {
        this.memberRepository = memberRepository;
        this.subscriptionRepository = subscriptionRepository;
        this.planRepository = planRepository;
        this.paymentRepository = paymentRepository;
        this.orgContext = orgContext;
        this.lifecycle = lifecycle;
        this.logRepo = logRepo;
    }

    private void audit(String orgId, String action, String detail) {
        SystemLog log = new SystemLog();
        log.setId(java.util.UUID.randomUUID().toString());
        log.setOrgId(orgId);
        log.setLevel("info");
        log.setAction(action);
        log.setMessage(detail);
        log.setUserId(orgContext.principal().uid());
        log.setCreatedAt(Instant.now());
        logRepo.save(log);
    }

    /**
     * Owner-assisted registration/renewal/upgrade: pick a plan, record how the
     * member paid. Cash activates immediately (funds verified by the recorder);
     * QR/UPI/other create a pending payment that a finance role verifies via
     * {@code POST /api/payments/{id}/verify} before the membership activates.
     */
    @PostMapping("/members/{id}/subscription")
    @Transactional
    public Map<String, Object> subscribe(@RequestHeader("X-Org-Id") String orgId,
                                         @RequestHeader(value = "Idempotency-Key", required = false) String idem,
                                         @PathVariable String id,
                                         @RequestBody Map<String, Object> body) {
        OrganizationMembership actor = orgContext.requireFinance(orgId);
        Member member = loadMember(orgId, actor, id);
        MembershipPlan plan = requireOrgPlan(orgId, str(body, "plan_id"));
        String method = strOr(body, "payment_method", "cash");
        if (!OFFLINE_METHODS.contains(method)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "invalid payment_method");
        }
        String startFrom = str(body, "start_from"); // "expiry" extends an active same-plan membership
        boolean activateNow = "cash".equals(method);

        // Idempotent replay: same key returns the recorded payment untouched.
        String idemKey = (idem != null && !idem.isBlank()) ? idem : str(body, "idempotency_key");
        if (idemKey != null) {
            var prior = paymentRepository.findByOrganizationIdAndIdempotencyKey(orgId, idemKey);
            if (prior.isPresent()) {
                return result(prior.get(), null);
            }
        }

        Payment p = lifecycle.recordPurchase(orgId, actor.getUserId(), member, plan,
                method, str(body, "transaction_ref"), idemKey, activateNow, startFrom);
        audit(orgId, "MEMBERSHIP_PAYMENT_RECORDED",
                "member=" + member.getId() + " plan=" + plan.getId()
                        + " method=" + method + " status=" + p.getStatus());

        MemberSubscription sub = null;
        if (!activateNow) {
            // Pending payment — nothing activates until verification.
        } else {
            sub = subscriptionRepository.findById(p.getMemberSubscriptionId()).orElse(null);
        }
        return result(p, sub);
    }

    /** Reversible suspension — profile, history and payments are preserved. */
    @PostMapping("/members/{id}/suspend")
    @Transactional
    public Member suspend(@RequestHeader("X-Org-Id") String orgId,
                          @PathVariable String id,
                          @RequestBody(required = false) Map<String, Object> body) {
        OrganizationMembership actor = orgContext.requireRole(orgId,
                "org_owner", "org_admin", "branch_manager");
        Member member = loadMember(orgId, actor, id);
        String reason = body != null ? str(body, "reason") : null;
        Member s = lifecycle.suspend(member, reason, actor.getUserId());
        audit(orgId, "MEMBER_SUSPENDED", "member=" + member.getId() + " reason=" + reason);
        return s;
    }

    /** Reactivation — requires a currently valid membership period. */
    @PostMapping("/members/{id}/reactivate")
    @Transactional
    public Member reactivate(@RequestHeader("X-Org-Id") String orgId,
                             @PathVariable String id) {
        OrganizationMembership actor = orgContext.requireRole(orgId,
                "org_owner", "org_admin", "branch_manager");
        Member member = loadMember(orgId, actor, id);
        Member r = lifecycle.reactivate(member);
        audit(orgId, "MEMBER_REACTIVATED", "member=" + member.getId());
        return r;
    }

    /**
     * Owner confirmation that a member paid before GymPro payment tracking.
     * Records a completed payment flagged {@code is_historical} with the
     * original payment date — it is deliberately excluded from current-period
     * revenue and never creates a subscription or changes membership dates.
     * Reactivation remains a separate, explicit owner action.
     */
    @PostMapping("/members/{id}/historical-payment")
    @Transactional
    public Map<String, Object> historicalPayment(@RequestHeader("X-Org-Id") String orgId,
                                                 @PathVariable String id,
                                                 @RequestBody Map<String, Object> body) {
        OrganizationMembership actor = orgContext.requireFinance(orgId);
        Member member = loadMember(orgId, actor, id);
        if (body.get("amount") == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "amount is required");
        }
        java.math.BigDecimal amount;
        try {
            amount = new java.math.BigDecimal(body.get("amount").toString());
        } catch (NumberFormatException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "invalid amount");
        }
        if (amount.signum() <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "amount must be positive");
        }
        String method = strOr(body, "payment_method", "other");
        if (!OFFLINE_METHODS.contains(method)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "invalid payment_method");
        }
        java.time.LocalDateTime paidAt = null;
        String paidAtRaw = str(body, "paid_at");
        if (paidAtRaw != null && !paidAtRaw.isBlank()) {
            try {
                paidAt = paidAtRaw.contains("T")
                        ? java.time.LocalDateTime.parse(paidAtRaw)
                        : java.time.LocalDate.parse(paidAtRaw).atStartOfDay();
            } catch (java.time.format.DateTimeParseException e) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "invalid paid_at");
            }
        }
        Payment p = new Payment();
        p.setId(java.util.UUID.randomUUID().toString());
        p.setOrganizationId(orgId);
        p.setBranchId(member.getBranchId());
        p.setMemberId(member.getId());
        p.setAmount(amount);
        p.setType("membership");
        p.setStatus("completed");
        p.setHistorical(true);
        p.setPaidAt(paidAt);
        p.setPaymentMethod(method);
        p.setTransactionRef(str(body, "transaction_ref"));
        p.setNote(str(body, "notes"));
        p.setRecordedBy(actor.getUserId());
        p.setVerifiedBy(actor.getUserId());
        p.setVerifiedAt(Instant.now());
        p.setCreatedAt(Instant.now());
        paymentRepository.save(p);
        audit(orgId, "HISTORICAL_PAYMENT_CONFIRMED",
                "member=" + member.getId() + " amount=" + amount + " paid_at=" + paidAtRaw);
        return Map.of("payment", p);
    }

    /**
     * Reconciliation worklist: every member classified by payment evidence.
     * An absent payment record never proves non-payment — owners review and
     * confirm historical payments or record outstanding ones explicitly.
     */
    @GetMapping("/members/reconciliation")
    public List<Map<String, Object>> reconciliation(@RequestHeader("X-Org-Id") String orgId) {
        OrganizationMembership m = orgContext.requireOps(orgId);
        String branch = orgContext.readBranchScope(m);
        List<Member> members = branch != null
                ? memberRepository.findByOrganizationIdAndBranchIdOrderByCreatedAtDesc(orgId, branch)
                : memberRepository.findByOrganizationIdOrderByCreatedAtDesc(orgId);
        Map<String, List<Payment>> byMember = new java.util.HashMap<>();
        for (Payment p : paymentRepository.findByOrganizationId(orgId)) {
            if (p.getMemberId() != null) {
                byMember.computeIfAbsent(p.getMemberId(), k -> new java.util.ArrayList<>()).add(p);
            }
        }
        java.time.LocalDate today = java.time.LocalDate.now();
        return members.stream().map(member -> {
            List<Payment> pays = byMember.getOrDefault(member.getId(), List.of());
            boolean hasPending = pays.stream().anyMatch(p -> "pending".equals(p.getStatus()));
            boolean hasCompleted = pays.stream().anyMatch(p -> "completed".equals(p.getStatus()));
            boolean expired = member.getExpiryDate() == null
                    || member.getExpiryDate().isBefore(today);
            String classification;
            if (hasPending) classification = "PAYMENT_PENDING";
            else if (expired) classification = "MEMBERSHIP_EXPIRED";
            else if (hasCompleted) classification = "PAYMENT_VERIFIED";
            else classification = "PAYMENT_RECONCILIATION_REQUIRED";
            Payment latest = pays.stream()
                    .max(java.util.Comparator.comparing(Payment::getCreatedAt,
                            java.util.Comparator.nullsLast(java.util.Comparator.naturalOrder())))
                    .orElse(null);
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("member_id", member.getId());
            row.put("name", member.getName());
            row.put("email", member.getEmail() != null ? member.getEmail() : "");
            row.put("phone", member.getPhone() != null ? member.getPhone() : "");
            row.put("membership_type", member.getMembershipType() != null ? member.getMembershipType() : "");
            row.put("plan_name", member.getPlanName() != null ? member.getPlanName() : "");
            row.put("expiry_date", member.getExpiryDate() != null ? member.getExpiryDate().toString() : "");
            row.put("account_status", member.getAccountStatus() != null ? member.getAccountStatus() : "ACTIVE");
            row.put("member_status", member.getStatus());
            row.put("classification", classification);
            row.put("payment_count", pays.size());
            row.put("has_historical", pays.stream().anyMatch(Payment::isHistorical));
            if (latest != null) {
                row.put("latest_payment_id", latest.getId());
                row.put("latest_payment_status", latest.getStatus());
                row.put("latest_payment_method", latest.getPaymentMethod() != null ? latest.getPaymentMethod() : "");
                row.put("latest_payment_amount", latest.getAmount());
            }
            pays.stream().filter(p -> "pending".equals(p.getStatus())).findFirst()
                    .ifPresent(p -> row.put("pending_payment_id", p.getId()));
            return row;
        }).toList();
    }

    /**
     * Finance verification of a pending offline payment (QR/UPI reference
     * confirmed against the gym's account). On success the linked membership
     * purchase activates in the same transaction. Idempotent: verifying an
     * already-verified payment returns it unchanged.
     */
    @PostMapping("/payments/{id}/verify")
    @Transactional
    public Map<String, Object> verifyPayment(@RequestHeader("X-Org-Id") String orgId,
                                             @PathVariable String id,
                                             @RequestBody(required = false) Map<String, Object> body) {
        OrganizationMembership actor = orgContext.requireFinance(orgId);
        Payment p = paymentRepository.findById(id)
                .filter(x -> orgId.equals(x.getOrganizationId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if ("completed".equals(p.getStatus())) {
            return Map.of("payment", p, "already_verified", true);
        }
        // Only a live pending payment can be verified — cancelled, failed or
        // refunded records must never activate a membership.
        if (!"pending".equals(p.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "payment_not_pending: status=" + p.getStatus());
        }
        Instant now = Instant.now();
        p.setStatus("completed");
        p.setVerifiedBy(actor.getUserId());
        p.setVerifiedAt(now);
        if (body != null && body.get("transaction_ref") != null) {
            p.setTransactionRef(str(body, "transaction_ref"));
        }

        MemberSubscription[] subHolder = new MemberSubscription[1];
        if (p.getMemberId() != null && p.getPlanId() != null && p.getMemberSubscriptionId() == null) {
            memberRepository.findById(p.getMemberId())
                    .filter(m -> orgId.equals(m.getOrganizationId()))
                    .ifPresent(member -> planRepository.findById(p.getPlanId())
                            .filter(pl -> orgId.equals(pl.getOrganizationId()))
                            .ifPresent(plan -> {
                                MemberSubscription sub = lifecycle.activate(member, plan, p.getId(),
                                        actor.getUserId(), null);
                                subHolder[0] = sub;
                                p.setMemberSubscriptionId(sub.getId());
                            }));
        }
        paymentRepository.save(p);
        audit(orgId, "PAYMENT_VERIFIED", "payment=" + p.getId()
                + " member=" + p.getMemberId() + " amount=" + p.getAmount());
        MemberSubscription sub = subHolder[0];
        return result(p, sub);
    }

    /**
     * Cancels a PENDING payment only — e.g. an accidental duplicate purchase
     * request. A reason is mandatory and the action is audit-logged. The
     * original record is preserved with status {@code cancelled}; completed
     * payments are never cancellable here (refunds are a separate workflow).
     * A cancelled payment can never be verified or activate a membership.
     */
    @PostMapping("/payments/{id}/cancel")
    @Transactional
    public Map<String, Object> cancelPayment(@RequestHeader("X-Org-Id") String orgId,
                                             @PathVariable String id,
                                             @RequestBody Map<String, Object> body) {
        OrganizationMembership actor = orgContext.requireFinance(orgId);
        Payment p = paymentRepository.findById(id)
                .filter(x -> orgId.equals(x.getOrganizationId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (!"pending".equals(p.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "only_pending_payments_can_be_cancelled: status=" + p.getStatus());
        }
        String reason = body != null ? str(body, "reason") : null;
        if (reason == null || reason.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "cancellation reason is required");
        }
        Instant now = Instant.now();
        p.setStatus("cancelled");
        p.setCancelledAt(now);
        p.setCancelledBy(actor.getUserId());
        p.setCancelReason(reason.trim());
        paymentRepository.save(p);
        audit(orgId, "PAYMENT_CANCELLED",
                "payment=" + p.getId() + " member=" + p.getMemberId()
                        + " amount=" + p.getAmount() + " reason=" + reason.trim());
        return Map.of("payment", p);
    }

    /** Financial summary for dashboards — collected vs pending vs refunded. */
    @GetMapping("/payments/summary")
    public Map<String, Object> paymentSummary(@RequestHeader("X-Org-Id") String orgId) {
        orgContext.requireFinance(orgId);
        Map<String, Object> out = new LinkedHashMap<>();
        var payments = paymentRepository.findByOrganizationId(orgId);
        java.math.BigDecimal collected = java.math.BigDecimal.ZERO;
        java.math.BigDecimal pending = java.math.BigDecimal.ZERO;
        java.math.BigDecimal refunded = java.math.BigDecimal.ZERO;
        java.math.BigDecimal cancelled = java.math.BigDecimal.ZERO;
        java.math.BigDecimal historical = java.math.BigDecimal.ZERO;
        java.math.BigDecimal cash = java.math.BigDecimal.ZERO;
        java.math.BigDecimal qr = java.math.BigDecimal.ZERO;
        java.math.BigDecimal online = java.math.BigDecimal.ZERO;
        for (Payment p : payments) {
            if (p.getAmount() == null) continue;
            // Historical confirmations record money received before GymPro
            // tracking — they must never inflate current-period revenue.
            if (p.isHistorical() && "completed".equals(p.getStatus())) {
                historical = historical.add(p.getAmount());
                continue;
            }
            switch (p.getStatus() == null ? "" : p.getStatus()) {
                case "completed" -> {
                    collected = collected.add(p.getAmount());
                    String m = p.getPaymentMethod() == null ? "" : p.getPaymentMethod();
                    if ("cash".equals(m)) cash = cash.add(p.getAmount());
                    else if ("qr".equals(m) || "upi".equals(m)) qr = qr.add(p.getAmount());
                    else online = online.add(p.getAmount());
                }
                case "pending" -> pending = pending.add(p.getAmount());
                case "refunded" -> refunded = refunded.add(p.getAmount());
                case "cancelled" -> cancelled = cancelled.add(p.getAmount());
                default -> { }
            }
        }
        out.put("collected", collected);
        out.put("pending", pending);
        out.put("refunded", refunded);
        out.put("cancelled", cancelled);
        out.put("net", collected.subtract(refunded));
        out.put("historical_total", historical);
        out.put("by_method", Map.of("cash", cash, "qr", qr, "online", online));
        return out;
    }

    /**
     * Legacy-membership review list: members carrying a free-text
     * membership_type but no linked organization plan. Owners map these to a
     * plan manually via the regular member update — nothing is auto-mapped.
     */
    @GetMapping("/members/unmapped")
    public List<Member> unmapped(@RequestHeader("X-Org-Id") String orgId) {
        OrganizationMembership m = orgContext.requireOps(orgId);
        String branch = orgContext.readBranchScope(m);
        List<Member> all = branch != null
                ? memberRepository.findByOrganizationIdAndBranchIdOrderByCreatedAtDesc(orgId, branch)
                : memberRepository.findByOrganizationIdOrderByCreatedAtDesc(orgId);
        return all.stream()
                .filter(x -> x.getMembershipType() != null && !x.getMembershipType().isBlank())
                .filter(x -> x.getPlanId() == null || x.getPlanId().isBlank())
                .toList();
    }

    // ── helpers ──────────────────────────────────────────────────────────

    private Member loadMember(String orgId, OrganizationMembership actor, String id) {
        return memberRepository.findById(id)
                .filter(x -> orgId.equals(x.getOrganizationId()))
                .filter(x -> orgContext.canSeeBranch(actor, x.getBranchId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private MembershipPlan requireOrgPlan(String orgId, String planId) {
        if (planId == null || planId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "plan_id is required");
        }
        return planRepository.findById(planId)
                .filter(p -> orgId.equals(p.getOrganizationId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "plan not found"));
    }

    private static Map<String, Object> result(Payment p, MemberSubscription sub) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("payment", p);
        out.put("activated", sub != null);
        if (sub != null) out.put("subscription", sub);
        return out;
    }

    private static String str(Map<String, Object> b, String k) {
        Object v = b.get(k);
        return v != null ? v.toString() : null;
    }

    private static String strOr(Map<String, Object> b, String k, String def) {
        String v = str(b, k);
        return v != null && !v.isBlank() ? v : def;
    }
}
