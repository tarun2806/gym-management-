package com.gympro.api.billing;

import com.gympro.api.auth.OrgContextService;
import com.gympro.api.model.Invoice;
import com.gympro.api.model.Member;
import com.gympro.api.model.OrganizationMembership;
import com.gympro.api.model.Payment;
import com.gympro.api.model.SystemLog;
import com.gympro.api.repository.InvoiceRepository;
import com.gympro.api.repository.MemberRepository;
import com.gympro.api.repository.PaymentRepository;
import com.gympro.api.repository.SystemLogRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Owner-facing invoice billing. Invoices are settled through the shared
 * payments ledger: {@code POST /{id}/payments} records a PENDING payment
 * (type=invoice, invoice_id link) that a finance role verifies via
 * {@code POST /api/payments/{id}/verify}. Outstanding balances are derived
 * from verified (completed) payments — never stored — so the ledger stays
 * authoritative. Invoice payments carry no plan_id and can never activate
 * or renew a membership.
 */
@RestController
@RequestMapping("/api/invoices")
public class InvoiceController {

    /** Canonical lifecycle: draft → unpaid → partially_paid → paid; unpaid/partial → overdue; any unpaid state → cancelled. */
    private static final List<String> CANCELLABLE = List.of("draft", "unpaid", "partially_paid", "overdue", "sent", "voided");
    private static final ObjectMapper JSON = new ObjectMapper();

    private final InvoiceRepository invoiceRepository;
    private final MemberRepository memberRepository;
    private final PaymentRepository paymentRepository;
    private final SystemLogRepository logRepo;
    private final OrgContextService orgContext;

    public InvoiceController(InvoiceRepository invoiceRepository,
                             MemberRepository memberRepository,
                             PaymentRepository paymentRepository,
                             SystemLogRepository logRepo,
                             OrgContextService orgContext) {
        this.invoiceRepository = invoiceRepository;
        this.memberRepository = memberRepository;
        this.paymentRepository = paymentRepository;
        this.logRepo = logRepo;
        this.orgContext = orgContext;
    }

    // ── reads ────────────────────────────────────────────────────────────

    @GetMapping
    public List<Map<String, Object>> list(@RequestHeader("X-Org-Id") String orgId,
                                          @RequestParam(required = false) String q,
                                          @RequestParam(required = false) String status) {
        OrganizationMembership m = orgContext.requireOps(orgId);
        String branch = orgContext.readBranchScope(m);
        List<Invoice> rows = branch != null
                ? invoiceRepository.findByOrganizationIdAndBranchId(orgId, branch)
                : invoiceRepository.findByOrganizationId(orgId);
        Map<String, Member> members = memberIndex(orgId);
        Map<String, BigDecimal> paidByInvoice = paidTotals(orgId);
        String needle = q == null ? "" : q.trim().toLowerCase();
        return rows.stream()
                .map(i -> view(i, members.get(i.getMemberId()), paidByInvoice))
                .filter(v -> needle.isEmpty() || matches(v, needle))
                .filter(v -> status == null || status.isBlank()
                        || normalizeStatus((String) v.get("status")).equals(normalizeStatus(status)))
                .toList();
    }

    @GetMapping("/{id}")
    public Map<String, Object> get(@RequestHeader("X-Org-Id") String orgId,
                                   @PathVariable String id) {
        OrganizationMembership m = orgContext.requireOps(orgId);
        Invoice i = loadInvoice(orgId, m, id);
        Map<String, Object> v = view(i, memberRepository.findById(i.getMemberId()).orElse(null),
                paidTotals(orgId));
        v.put("items", parseItems(i.getItems()));
        v.put("payments", paymentRepository.findByInvoiceId(i.getId()).stream()
                .sorted(java.util.Comparator.comparing(Payment::getCreatedAt,
                        java.util.Comparator.nullsLast(java.util.Comparator.naturalOrder())))
                .map(this::paymentView).toList());
        return v;
    }

    // ── create ───────────────────────────────────────────────────────────

    @PostMapping
    @Transactional
    public Map<String, Object> create(@RequestHeader("X-Org-Id") String orgId,
                                      @RequestBody Map<String, Object> body) {
        OrganizationMembership m = orgContext.requireRole(orgId,
                "org_owner", "org_admin", "branch_manager", "staff");
        String memberId = str(body, "member_id");
        if (memberId == null || memberId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "member_id is required");
        }
        // The billed member must belong to this org AND be visible to the
        // actor's branch scope — a client-supplied id is never trusted.
        Member member = memberRepository.findById(memberId)
                .filter(mm -> orgId.equals(mm.getOrganizationId()))
                .filter(mm -> orgContext.canSeeBranch(m, mm.getBranchId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "member_id does not belong to this organization"));

        List<Map<String, Object>> items = parseItemInputs(body.get("items"));
        if (items.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "at least one line item is required");
        }
        BigDecimal subtotal = BigDecimal.ZERO;
        for (Map<String, Object> it : items) {
            subtotal = subtotal.add((BigDecimal) it.get("line_total"));
        }
        BigDecimal discount = nonNegative(body.get("discount_amount"), "discount_amount");
        if (discount.compareTo(subtotal) > 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "discount cannot exceed subtotal");
        }
        BigDecimal tax = nonNegative(body.get("tax"), "tax");
        BigDecimal total = subtotal.subtract(discount).add(tax)
                .setScale(2, RoundingMode.HALF_UP);
        if (total.signum() <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "invoice total must be positive");
        }

        Invoice i = new Invoice();
        i.setId(UUID.randomUUID().toString());
        i.setOrganizationId(orgId);
        i.setBranchId(member.getBranchId() != null ? member.getBranchId()
                : orgContext.resolveBranchId(orgId, m, body.get("branch_id")));
        i.setInvoiceNumber(nextInvoiceNumber(orgId));
        i.setMemberId(member.getId());
        i.setAmount(total);
        i.setStatus(strOr(body, "status", "draft"));
        if (!List.of("draft", "unpaid").contains(i.getStatus())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "new invoices must be draft or unpaid");
        }
        i.setIssuedDate(date(body, "issued_date") != null ? date(body, "issued_date") : LocalDate.now());
        i.setDueDate(date(body, "due_date"));
        i.setItems(writeItems(items));
        i.setSubtotal(subtotal.setScale(2, RoundingMode.HALF_UP));
        i.setDiscountAmount(discount.setScale(2, RoundingMode.HALF_UP));
        i.setTax(tax.setScale(2, RoundingMode.HALF_UP));
        i.setTotal(total);
        i.setNotes(str(body, "notes"));
        i.setCreatedAt(Instant.now());
        Invoice saved = invoiceRepository.save(i);
        audit(orgId, "INVOICE_CREATED", "invoice=" + saved.getId()
                + " number=" + saved.getInvoiceNumber() + " member=" + member.getId()
                + " total=" + total);
        return view(saved, member, Map.of());
    }

    // ── lifecycle ────────────────────────────────────────────────────────

    /** Issue a draft invoice (draft → unpaid). Other transitions go through payments/cancel. */
    @PatchMapping("/{id}/status")
    @Transactional
    public Map<String, Object> setStatus(@RequestHeader("X-Org-Id") String orgId,
                                         @PathVariable String id,
                                         @RequestBody Map<String, Object> body) {
        OrganizationMembership m = orgContext.requireRole(orgId,
                "org_owner", "org_admin", "branch_manager", "staff");
        Invoice i = loadInvoice(orgId, m, id);
        String status = str(body, "status");
        if (!"unpaid".equals(status)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "invoices become paid only through recorded payments; use /cancel to cancel");
        }
        if (!"draft".equals(normalizeStatus(i.getStatus()))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "only draft invoices can be issued");
        }
        i.setStatus("unpaid");
        if (i.getIssuedDate() == null) i.setIssuedDate(LocalDate.now());
        return view(invoiceRepository.save(i), null, paidTotals(orgId));
    }

    /**
     * Records a payment against the invoice into the shared ledger as a
     * PENDING payment — a finance role verifies it via
     * {@code POST /api/payments/{id}/verify} before it counts toward the
     * outstanding balance. Amount must be positive and cannot exceed the
     * outstanding balance (completed + pending payments already committed).
     */
    @PostMapping("/{id}/payments")
    @Transactional
    public Map<String, Object> recordPayment(@RequestHeader("X-Org-Id") String orgId,
                                             @PathVariable String id,
                                             @RequestHeader(value = "Idempotency-Key", required = false) String idemHeader,
                                             @RequestBody Map<String, Object> body) {
        OrganizationMembership actor = orgContext.requireFinance(orgId);
        Invoice inv = loadInvoice(orgId, actor, id);
        String eff = effectiveStatus(inv, committedPaid(orgId, inv.getId()));
        if ("cancelled".equals(eff) || "paid".equals(eff)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "invoice_" + eff + ": no further payments accepted");
        }
        BigDecimal amount = decimal(body.get("amount"));
        if (amount == null || amount.signum() <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "amount must be positive");
        }
        BigDecimal total = inv.getTotal() != null ? inv.getTotal() : inv.getAmount();
        BigDecimal committed = committedPaid(orgId, inv.getId());
        BigDecimal outstanding = total.subtract(committed);
        if (amount.compareTo(outstanding) > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "amount exceeds outstanding balance " + outstanding);
        }
        String method = strOr(body, "payment_method", "cash");
        if (!List.of("cash", "upi", "qr", "card", "bank_transfer", "online", "other").contains(method)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "invalid payment_method");
        }
        String idemKey = idemHeader != null && !idemHeader.isBlank()
                ? idemHeader : str(body, "idempotency_key");
        if (idemKey != null) {
            var prior = paymentRepository.findByOrganizationIdAndIdempotencyKey(orgId, idemKey);
            if (prior.isPresent()) {
                Payment e = prior.get();
                if (!inv.getId().equals(e.getInvoiceId())) {
                    throw new ResponseStatusException(HttpStatus.CONFLICT,
                            "idempotency key already used for a different payment");
                }
                return Map.of("payment", e);
            }
        }
        Payment p = new Payment();
        p.setId(UUID.randomUUID().toString());
        p.setOrganizationId(orgId);
        p.setBranchId(inv.getBranchId());
        p.setMemberId(inv.getMemberId());
        p.setInvoiceId(inv.getId());
        p.setAmount(amount.setScale(2, RoundingMode.HALF_UP));
        p.setType("invoice");
        p.setStatus("pending");
        p.setPaymentMethod(method);
        p.setTransactionRef(str(body, "transaction_ref"));
        p.setNote(str(body, "note"));
        p.setRecordedBy(actor.getUserId());
        p.setIdempotencyKey(idemKey);
        p.setCreatedAt(Instant.now());
        Payment saved = paymentRepository.save(p);
        audit(orgId, "INVOICE_PAYMENT_RECORDED",
                "invoice=" + inv.getId() + " payment=" + saved.getId()
                        + " amount=" + saved.getAmount() + " member=" + inv.getMemberId());
        return Map.of("payment", saved, "invoice", view(inv, null, paidTotals(orgId)));
    }

    /**
     * Cancels an invoice that has no verified payments. The reason is
     * mandatory and audit-logged; the record is preserved. Invoices with any
     * payment activity cannot be cancelled — refunds are a separate workflow.
     */
    @PostMapping("/{id}/cancel")
    @Transactional
    public Map<String, Object> cancel(@RequestHeader("X-Org-Id") String orgId,
                                      @PathVariable String id,
                                      @RequestBody Map<String, Object> body) {
        OrganizationMembership actor = orgContext.requireRole(orgId,
                "org_owner", "org_admin", "branch_manager");
        Invoice i = loadInvoice(orgId, actor, id);
        if (!CANCELLABLE.contains(normalizeStatus(i.getStatus()))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "invoice cannot be cancelled in status " + i.getStatus());
        }
        if (!paymentRepository.findByInvoiceId(i.getId()).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "invoice has payment activity — use the refund workflow instead");
        }
        String reason = str(body, "reason");
        if (reason == null || reason.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "cancellation reason is required");
        }
        i.setStatus("cancelled");
        i.setCancelledAt(Instant.now());
        i.setCancelledBy(actor.getUserId());
        i.setCancelReason(reason.trim());
        Invoice saved = invoiceRepository.save(i);
        audit(orgId, "INVOICE_CANCELLED",
                "invoice=" + i.getId() + " number=" + i.getInvoiceNumber()
                        + " reason=" + reason.trim());
        return view(saved, null, paidTotals(orgId));
    }

    /** Draft invoices with zero payment activity may be removed; everything else is history. */
    @DeleteMapping("/{id}")
    public org.springframework.http.ResponseEntity<Void> delete(@RequestHeader("X-Org-Id") String orgId,
                                                                @PathVariable String id) {
        OrganizationMembership m = orgContext.requireRole(orgId, "org_owner", "org_admin");
        Invoice i = loadInvoice(orgId, m, id);
        if (!"draft".equals(normalizeStatus(i.getStatus()))
                || !paymentRepository.findByInvoiceId(i.getId()).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "only unpaid draft invoices without payments can be deleted — cancel instead");
        }
        invoiceRepository.delete(i);
        return org.springframework.http.ResponseEntity.noContent().build();
    }

    // ── helpers ──────────────────────────────────────────────────────────

    private Invoice loadInvoice(String orgId, OrganizationMembership actor, String id) {
        return invoiceRepository.findById(id)
                .filter(x -> orgId.equals(x.getOrganizationId()))
                .filter(x -> orgContext.canSeeBranch(actor, x.getBranchId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private Map<String, Member> memberIndex(String orgId) {
        Map<String, Member> out = new LinkedHashMap<>();
        for (Member mm : memberRepository.findByOrganizationIdOrderByCreatedAtDesc(orgId)) {
            out.put(mm.getId(), mm);
        }
        return out;
    }

    /** Completed (verified) payment totals per invoice. */
    private Map<String, BigDecimal> paidTotals(String orgId) {
        Map<String, BigDecimal> out = new LinkedHashMap<>();
        for (Payment p : paymentRepository.findByOrganizationId(orgId)) {
            if (p.getInvoiceId() == null || !"completed".equals(p.getStatus())) continue;
            out.merge(p.getInvoiceId(), p.getAmount() != null ? p.getAmount() : BigDecimal.ZERO, BigDecimal::add);
        }
        return out;
    }

    /** Completed + pending invoice payments — what is already committed against the balance. */
    private BigDecimal committedPaid(String orgId, String invoiceId) {
        BigDecimal sum = BigDecimal.ZERO;
        for (Payment p : paymentRepository.findByInvoiceId(invoiceId)) {
            if ("completed".equals(p.getStatus()) || "pending".equals(p.getStatus())) {
                sum = sum.add(p.getAmount() != null ? p.getAmount() : BigDecimal.ZERO);
            }
        }
        return sum;
    }

    /**
     * Derives the lifecycle status from stored state + verified payments +
     * due date. Legacy 'sent' reads as unpaid, 'voided' as cancelled.
     */
    private String effectiveStatus(Invoice i, BigDecimal paid) {
        String stored = normalizeStatus(i.getStatus());
        if ("cancelled".equals(stored) || "draft".equals(stored)) return stored;
        BigDecimal total = i.getTotal() != null ? i.getTotal() : i.getAmount();
        if (total != null && paid != null && paid.compareTo(total) >= 0) return "paid";
        if (paid != null && paid.signum() > 0) return "partially_paid";
        if (i.getDueDate() != null && i.getDueDate().isBefore(LocalDate.now())) return "overdue";
        return "unpaid";
    }

    private static String normalizeStatus(String s) {
        if (s == null) return "draft";
        return switch (s) {
            case "sent" -> "unpaid";
            case "voided" -> "cancelled";
            default -> s;
        };
    }

    private Map<String, Object> view(Invoice i, Member member, Map<String, BigDecimal> paidByInvoice) {
        BigDecimal paid = paidByInvoice != null ? paidByInvoice.getOrDefault(i.getId(), BigDecimal.ZERO) : BigDecimal.ZERO;
        // When the caller didn't supply the paid map, fall back to stored paid_date/amount heuristic is avoided —
        // callers pass paidTotals(orgId) or Map.of() for just-created invoices (paid=0).
        BigDecimal total = i.getTotal() != null ? i.getTotal() : i.getAmount();
        Map<String, Object> v = new LinkedHashMap<>();
        v.put("id", i.getId());
        v.put("invoice_number", i.getInvoiceNumber());
        v.put("member_id", i.getMemberId());
        if (member != null) {
            v.put("member_name", member.getName());
            v.put("member_phone", member.getPhone() != null ? member.getPhone() : "");
            v.put("member_email", member.getEmail() != null ? member.getEmail() : "");
            v.put("member_plan", member.getPlanName() != null ? member.getPlanName() : "");
            v.put("member_account_status", member.getAccountStatus() != null ? member.getAccountStatus() : "ACTIVE");
        }
        v.put("amount", i.getAmount());
        v.put("subtotal", i.getSubtotal());
        v.put("discount_amount", i.getDiscountAmount());
        v.put("tax", i.getTax());
        v.put("total", total);
        v.put("amount_paid", paid);
        v.put("outstanding", total != null ? total.subtract(paid).max(BigDecimal.ZERO) : BigDecimal.ZERO);
        v.put("status", effectiveStatus(i, paid));
        v.put("stored_status", i.getStatus());
        v.put("due_date", i.getDueDate() != null ? i.getDueDate().toString() : "");
        v.put("issued_date", i.getIssuedDate() != null ? i.getIssuedDate().toString() : "");
        v.put("paid_date", i.getPaidDate() != null ? i.getPaidDate().toString() : "");
        v.put("notes", i.getNotes() != null ? i.getNotes() : "");
        v.put("cancel_reason", i.getCancelReason() != null ? i.getCancelReason() : "");
        v.put("created_at", i.getCreatedAt() != null ? i.getCreatedAt().toString() : "");
        return v;
    }

    private Map<String, Object> paymentView(Payment p) {
        Map<String, Object> v = new LinkedHashMap<>();
        v.put("id", p.getId());
        v.put("amount", p.getAmount());
        v.put("status", p.getStatus());
        v.put("payment_method", p.getPaymentMethod() != null ? p.getPaymentMethod() : "");
        v.put("transaction_ref", p.getTransactionRef() != null ? p.getTransactionRef() : "");
        v.put("note", p.getNote() != null ? p.getNote() : "");
        v.put("recorded_by", p.getRecordedBy() != null ? p.getRecordedBy() : "");
        v.put("verified_by", p.getVerifiedBy() != null ? p.getVerifiedBy() : "");
        v.put("created_at", p.getCreatedAt() != null ? p.getCreatedAt().toString() : "");
        return v;
    }

    private boolean matches(Map<String, Object> v, String needle) {
        return String.valueOf(v.get("invoice_number")).toLowerCase().contains(needle)
                || String.valueOf(v.get("member_name")).toLowerCase().contains(needle)
                || String.valueOf(v.get("member_phone")).contains(needle)
                || String.valueOf(v.get("member_email")).toLowerCase().contains(needle);
    }

    /** Parse client line items [{description, quantity, unit_price}] → validated rows with line_total. */
    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> parseItemInputs(Object raw) {
        List<Map<String, Object>> out = new ArrayList<>();
        List<?> src = raw instanceof String s && !s.isBlank()
                ? parseJsonArray(s)
                : raw instanceof List<?> l ? l : List.of();
        for (Object o : src) {
            if (!(o instanceof Map)) continue;
            Map<String, Object> it = (Map<String, Object>) o;
            String desc = str(it, "description");
            if (desc == null || desc.isBlank()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "item description is required");
            }
            BigDecimal qty = decimal(it.get("quantity"));
            BigDecimal price = decimal(it.get("unit_price"));
            if (qty == null || qty.signum() <= 0 || price == null || price.signum() < 0) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "item quantity must be positive and unit_price non-negative");
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("description", desc.trim());
            row.put("quantity", qty);
            row.put("unit_price", price.setScale(2, RoundingMode.HALF_UP));
            row.put("line_total", qty.multiply(price).setScale(2, RoundingMode.HALF_UP));
            out.add(row);
        }
        return out;
    }

    private List<?> parseJsonArray(String s) {
        try {
            return JSON.readValue(s, List.class);
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "items must be a JSON array");
        }
    }

    private String writeItems(List<Map<String, Object>> items) {
        try {
            return JSON.writeValueAsString(items);
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "failed to serialize items");
        }
    }

    private List<Map<String, Object>> parseItems(String json) {
        if (json == null || json.isBlank()) return List.of();
        try {
            return JSON.readValue(json, List.class);
        } catch (Exception e) {
            return List.of();
        }
    }

    /** INV-YYYYMM-XXXX — server-generated, unique per org (retry on collision). */
    private String nextInvoiceNumber(String orgId) {
        String prefix = "INV-" + LocalDate.now().toString().substring(0, 7).replace("-", "") + "-";
        for (int attempt = 0; attempt < 8; attempt++) {
            String candidate = prefix + String.format("%04d", UUID.randomUUID().hashCode() & 0x7FFF & 0x3FFF);
            if (invoiceRepository.findByOrganizationIdAndInvoiceNumber(orgId, candidate).isEmpty()) {
                return candidate;
            }
        }
        return prefix + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
    }

    private void audit(String orgId, String action, String detail) {
        SystemLog log = new SystemLog();
        log.setId(UUID.randomUUID().toString());
        log.setOrgId(orgId);
        log.setLevel("info");
        log.setAction(action);
        log.setMessage(detail);
        log.setUserId(orgContext.principal().uid());
        log.setCreatedAt(Instant.now());
        logRepo.save(log);
    }

    private static String str(Map<String, Object> b, String k) {
        Object v = b.get(k);
        return v != null ? v.toString() : null;
    }

    private static String strOr(Map<String, Object> b, String k, String def) {
        String v = str(b, k);
        return v != null && !v.isBlank() ? v : def;
    }

    private static BigDecimal nonNegative(Object v, String field) {
        BigDecimal d = v instanceof BigDecimal b ? b : decimal(v);
        if (d == null) return BigDecimal.ZERO;
        if (d.signum() < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, field + " cannot be negative");
        }
        return d;
    }

    private static BigDecimal decimal(Object v) {
        if (v == null) return null;
        try {
            return new BigDecimal(v.toString());
        } catch (NumberFormatException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "invalid decimal value");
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
