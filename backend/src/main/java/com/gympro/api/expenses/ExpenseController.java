package com.gympro.api.expenses;

import com.gympro.api.auth.OrgContextService;
import com.gympro.api.model.Expense;
import com.gympro.api.model.OrganizationMembership;
import com.gympro.api.model.SystemLog;
import com.gympro.api.repository.ExpenseRepository;
import com.gympro.api.repository.SystemLogRepository;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/expenses")
public class ExpenseController {

    private final ExpenseRepository expenseRepository;
    private final SystemLogRepository logRepo;
    private final OrgContextService orgContext;

    public ExpenseController(ExpenseRepository expenseRepository,
                             SystemLogRepository logRepo,
                             OrgContextService orgContext) {
        this.expenseRepository = expenseRepository;
        this.logRepo = logRepo;
        this.orgContext = orgContext;
    }

    @GetMapping
    public List<Map<String, Object>> list(@RequestHeader("X-Org-Id") String orgId,
                                          @RequestParam(required = false) String from,
                                          @RequestParam(required = false) String to,
                                          @RequestParam(required = false) String category,
                                          @RequestParam(required = false) String status,
                                          @RequestParam(required = false) String q) {
        OrganizationMembership m = orgContext.requireFinance(orgId);
        String branch = orgContext.readBranchScope(m);
        List<Expense> rows = branch != null
                ? expenseRepository.findByOrganizationIdAndBranchId(orgId, branch)
                : expenseRepository.findByOrganizationId(orgId);

        LocalDate f = parseDate(from);
        LocalDate t = parseDate(to);
        String cat = category == null ? null : category.trim().toLowerCase(Locale.ROOT);
        String st = status == null ? null : status.trim().toLowerCase(Locale.ROOT);
        String needle = q == null ? null : q.trim().toLowerCase(Locale.ROOT);

        return rows.stream()
                .filter(e -> f == null || (e.getDate() != null && !e.getDate().isBefore(f)))
                .filter(e -> t == null || (e.getDate() != null && !e.getDate().isAfter(t)))
                .filter(e -> cat == null || (e.getCategory() != null
                        && e.getCategory().toLowerCase(Locale.ROOT).equals(cat)))
                .filter(e -> st == null || paymentStatus(e).equals(st)
                        || (e.getStatus() != null && e.getStatus().equalsIgnoreCase(st)))
                .filter(e -> needle == null || needle.isEmpty()
                        || (e.getDescription() != null && e.getDescription().toLowerCase(Locale.ROOT).contains(needle))
                        || (e.getVendor() != null && e.getVendor().toLowerCase(Locale.ROOT).contains(needle)))
                .map(this::view)
                .toList();
    }

    @PostMapping
    @Transactional
    public Map<String, Object> create(@RequestHeader("X-Org-Id") String orgId, @RequestBody Map<String, Object> body) {
        OrganizationMembership m = orgContext.requireRole(orgId, "org_owner", "org_admin", "branch_manager", "staff");
        Expense e = new Expense();
        e.setId(UUID.randomUUID().toString());
        e.setOrganizationId(orgId);
        e.setBranchId(orgContext.resolveBranchId(orgId, m, body.get("branch_id")));
        e.setCategory(str(body, "category"));
        e.setDescription(str(body, "description"));
        e.setAmount(amount(body));
        e.setDate(date(body, "date") != null ? date(body, "date") : LocalDate.now());
        e.setDueDate(date(body, "due_date"));
        e.setPaymentMethod(str(body, "payment_method"));
        e.setVendor(str(body, "vendor"));
        e.setReceiptUrl(str(body, "receipt_url"));
        e.setNotes(str(body, "notes"));
        e.setRecurring(bool(body, "recurring"));
        e.setRecurrenceFreq(str(body, "recurrence_freq"));
        e.setStatus("pending");
        e.setCreatedAt(Instant.now());
        if (e.getAmount() == null || e.getAmount().signum() <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "amount must be positive");
        }
        // If payment details are supplied at creation, record as paid immediately.
        boolean markPaid = bool(body, "mark_paid");
        if (markPaid) {
            e.setPaidDate(e.getDate());
            e.setPaymentReference(str(body, "payment_reference"));
        }
        Expense saved = expenseRepository.save(e);
        audit(orgId, "EXPENSE_CREATED", "Expense " + saved.getId() + " " + saved.getAmount());
        return view(saved);
    }

    /** Edit — only pending/approved, unpaid, non-cancelled expenses. */
    @PatchMapping("/{id}")
    @Transactional
    public Map<String, Object> update(@RequestHeader("X-Org-Id") String orgId,
                                      @PathVariable String id,
                                      @RequestBody Map<String, Object> body) {
        OrganizationMembership m = orgContext.requireRole(orgId, "org_owner", "org_admin", "branch_manager", "staff");
        Expense e = findScoped(orgId, m, id);
        if (e.getCancelledAt() != null || "cancelled".equals(e.getStatus())
                || "rejected".equals(e.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Expense cannot be edited");
        }
        if (e.getPaidDate() != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Paid expenses cannot be edited");
        }
        if (body.containsKey("category")) e.setCategory(str(body, "category"));
        if (body.containsKey("description")) e.setDescription(str(body, "description"));
        if (body.containsKey("amount")) {
            BigDecimal amt = amount(body);
            if (amt == null || amt.signum() <= 0) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "amount must be positive");
            }
            e.setAmount(amt);
        }
        if (body.containsKey("date")) e.setDate(date(body, "date"));
        if (body.containsKey("due_date")) e.setDueDate(date(body, "due_date"));
        if (body.containsKey("payment_method")) e.setPaymentMethod(str(body, "payment_method"));
        if (body.containsKey("vendor")) e.setVendor(str(body, "vendor"));
        if (body.containsKey("receipt_url")) e.setReceiptUrl(str(body, "receipt_url"));
        if (body.containsKey("notes")) e.setNotes(str(body, "notes"));
        if (body.containsKey("recurring")) e.setRecurring(bool(body, "recurring"));
        if (body.containsKey("recurrence_freq")) e.setRecurrenceFreq(str(body, "recurrence_freq"));
        Expense saved = expenseRepository.save(e);
        audit(orgId, "EXPENSE_UPDATED", "Expense " + id + " updated");
        return view(saved);
    }

    /** Approve/reject — owner/admin only, records who approved. */
    @PatchMapping("/{id}/status")
    public Map<String, Object> setStatus(@RequestHeader("X-Org-Id") String orgId,
                                         @PathVariable String id,
                                         @RequestBody Map<String, Object> body) {
        OrganizationMembership m = orgContext.requireRole(orgId, "org_owner", "org_admin");
        Expense e = findScoped(orgId, m, id);
        if (e.getCancelledAt() != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Expense is cancelled");
        }
        String status = str(body, "status");
        if (!List.of("approved", "rejected", "pending").contains(status)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "invalid status");
        }
        e.setStatus(status);
        if ("approved".equals(status)) {
            e.setApprovedBy(orgContext.principal().uid());
            e.setApprovedAt(Instant.now());
            audit(orgId, "EXPENSE_APPROVED", "Expense " + id + " approved");
        } else if ("rejected".equals(status)) {
            audit(orgId, "EXPENSE_REJECTED", "Expense " + id + " rejected");
        }
        return view(expenseRepository.save(e));
    }

    /**
     * Record payment for an approved expense. Sets paid_date, payment
     * reference; expense then feeds cash-basis P&L exactly once.
     */
    @PostMapping("/{id}/pay")
    @Transactional
    public Map<String, Object> pay(@RequestHeader("X-Org-Id") String orgId,
                                   @PathVariable String id,
                                   @RequestBody Map<String, Object> body) {
        OrganizationMembership m = orgContext.requireRole(orgId, "org_owner", "org_admin");
        Expense e = findScoped(orgId, m, id);
        if (e.getCancelledAt() != null || "cancelled".equals(e.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Expense is cancelled");
        }
        if ("rejected".equals(e.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Rejected expense cannot be paid");
        }
        if (e.getPaidDate() != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Expense already paid");
        }
        LocalDate paidOn = date(body, "paid_date");
        e.setPaidDate(paidOn != null ? paidOn : LocalDate.now());
        String ref = str(body, "payment_reference");
        if (ref != null) e.setPaymentReference(ref);
        String method = str(body, "payment_method");
        if (method != null) e.setPaymentMethod(method);
        Expense saved = expenseRepository.save(e);
        audit(orgId, "EXPENSE_PAID", "Expense " + id + " paid on " + saved.getPaidDate());
        return view(saved);
    }

    /** Cancel an unpaid expense — preserves the record, mandatory reason. */
    @PostMapping("/{id}/cancel")
    @Transactional
    public Map<String, Object> cancel(@RequestHeader("X-Org-Id") String orgId,
                                      @PathVariable String id,
                                      @RequestBody Map<String, Object> body) {
        OrganizationMembership m = orgContext.requireRole(orgId, "org_owner", "org_admin");
        Expense e = findScoped(orgId, m, id);
        if (e.getPaidDate() != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Paid expenses cannot be cancelled — use a refund workflow");
        }
        if (e.getCancelledAt() != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Expense already cancelled");
        }
        String reason = str(body, "reason");
        if (reason == null || reason.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Cancellation reason is required");
        }
        e.setCancelledAt(Instant.now());
        e.setCancelledBy(orgContext.principal().uid());
        e.setCancelReason(reason);
        e.setStatus("cancelled");
        Expense saved = expenseRepository.save(e);
        audit(orgId, "EXPENSE_CANCELLED", "Expense " + id + " cancelled: " + reason);
        return view(saved);
    }

    /** Delete only unpaid, unapproved drafts — preserves financial history. */
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@RequestHeader("X-Org-Id") String orgId, @PathVariable String id) {
        OrganizationMembership m = orgContext.requireRole(orgId, "org_owner", "org_admin");
        Expense e = findScoped(orgId, m, id);
        if (e.getPaidDate() != null || "approved".equals(e.getStatus()) || e.getApprovedAt() != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Only unapproved draft expenses can be deleted — cancel instead");
        }
        expenseRepository.delete(e);
        return ResponseEntity.noContent().build();
    }

    // ------------------------------------------------------------------

    private Expense findScoped(String orgId, OrganizationMembership m, String id) {
        return expenseRepository.findById(id)
                .filter(x -> x.getOrganizationId().equals(orgId))
                .filter(x -> orgContext.canSeeBranch(m, x.getBranchId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    /** unpaid | paid | overdue | cancelled — derived, never stored. */
    private String paymentStatus(Expense e) {
        if (e.getCancelledAt() != null || "cancelled".equals(e.getStatus())) return "cancelled";
        if ("rejected".equals(e.getStatus())) return "rejected";
        if (e.getPaidDate() != null) return "paid";
        if (e.getDueDate() != null && e.getDueDate().isBefore(LocalDate.now())
                && "approved".equals(e.getStatus())) return "overdue";
        return "unpaid";
    }

    private Map<String, Object> view(Expense e) {
        java.util.LinkedHashMap<String, Object> v = new java.util.LinkedHashMap<>();
        v.put("id", e.getId());
        v.put("organization_id", e.getOrganizationId());
        v.put("branch_id", e.getBranchId());
        v.put("category", e.getCategory());
        v.put("description", e.getDescription());
        v.put("amount", e.getAmount());
        v.put("date", e.getDate());
        v.put("due_date", e.getDueDate());
        v.put("paid_date", e.getPaidDate());
        v.put("payment_method", e.getPaymentMethod());
        v.put("payment_reference", e.getPaymentReference());
        v.put("vendor", e.getVendor());
        v.put("receipt_url", e.getReceiptUrl());
        v.put("status", e.getStatus());
        v.put("payment_status", paymentStatus(e));
        v.put("approved_by", e.getApprovedBy());
        v.put("approved_at", e.getApprovedAt());
        v.put("cancelled_at", e.getCancelledAt());
        v.put("cancel_reason", e.getCancelReason());
        v.put("recurring", e.isRecurring());
        v.put("recurrence_freq", e.getRecurrenceFreq());
        v.put("notes", e.getNotes());
        v.put("created_at", e.getCreatedAt());
        return v;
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

    private static boolean bool(Map<String, Object> b, String k) {
        Object v = b.get(k);
        return v instanceof Boolean bv ? bv : "true".equalsIgnoreCase(String.valueOf(v));
    }

    private static BigDecimal amount(Map<String, Object> b) {
        String v = str(b, "amount");
        if (v == null || v.isBlank()) return null;
        try {
            return new BigDecimal(v);
        } catch (NumberFormatException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "invalid amount");
        }
    }

    private static LocalDate date(Map<String, Object> b, String k) {
        String v = str(b, k);
        if (v == null || v.isBlank()) return null;
        try {
            return LocalDate.parse(v);
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "invalid date for " + k);
        }
    }

    private static LocalDate parseDate(String s) {
        if (s == null || s.isBlank()) return null;
        try {
            return LocalDate.parse(s.trim());
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "invalid date: " + s);
        }
    }
}
