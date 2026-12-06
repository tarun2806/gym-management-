package com.gympro.api.finance;

import com.gympro.api.auth.OrgContextService;
import com.gympro.api.model.*;
import com.gympro.api.repository.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.*;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Consolidated finance read API: dashboard summary, period P&L, and the
 * employee directory used by payroll. All figures are computed server-side
 * from the payments ledger, expenses and payroll_entries — cash basis:
 * revenue counts when a payment is COMPLETED, expenses when approved/paid,
 * staff costs when payroll is PAID. Nothing here trusts client totals.
 */
@RestController
@RequestMapping("/api/finance")
public class FinanceController {

    private final OrgContextService orgContext;
    private final PaymentRepository paymentRepository;
    private final ExpenseRepository expenseRepository;
    private final PayrollEntryRepository payrollRepository;
    private final InvoiceRepository invoiceRepository;
    private final OrganizationMembershipRepository membershipRepository;
    private final UserRepository userRepository;
    private final TrainerRepository trainerRepository;
    private final BranchRepository branchRepository;

    public FinanceController(OrgContextService orgContext,
                             PaymentRepository paymentRepository,
                             ExpenseRepository expenseRepository,
                             PayrollEntryRepository payrollRepository,
                             InvoiceRepository invoiceRepository,
                             OrganizationMembershipRepository membershipRepository,
                             UserRepository userRepository,
                             TrainerRepository trainerRepository,
                             BranchRepository branchRepository) {
        this.orgContext = orgContext;
        this.paymentRepository = paymentRepository;
        this.expenseRepository = expenseRepository;
        this.payrollRepository = payrollRepository;
        this.invoiceRepository = invoiceRepository;
        this.membershipRepository = membershipRepository;
        this.userRepository = userRepository;
        this.trainerRepository = trainerRepository;
        this.branchRepository = branchRepository;
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    private record Range(LocalDate from, LocalDate to) {}

    private Range range(String from, String to) {
        LocalDate f = parseDate(from);
        LocalDate t = parseDate(to);
        if (f == null || t == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "from and to (YYYY-MM-DD) are required");
        }
        if (t.isBefore(f)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "to must not be before from");
        }
        if (t.isAfter(f.plusYears(3))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "date range too large");
        }
        return new Range(f, t);
    }

    private static LocalDate parseDate(String s) {
        if (s == null || s.isBlank()) return null;
        try {
            return LocalDate.parse(s.trim());
        } catch (DateTimeParseException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "invalid date: " + s);
        }
    }

    /** Effective accounting date for a completed payment (org-local). */
    private LocalDate paymentDate(Payment p, ZoneId zone) {
        if (p.getPaidAt() != null) {
            return p.getPaidAt().atZone(zone).toLocalDate();
        }
        Instant at = p.getVerifiedAt() != null ? p.getVerifiedAt() : p.getCreatedAt();
        return at == null ? null : at.atZone(zone).toLocalDate();
    }

    private boolean inRange(LocalDate d, Range r) {
        return d != null && !d.isBefore(r.from()) && !d.isAfter(r.to());
    }

    private static BigDecimal sum(Collection<BigDecimal> vals) {
        return vals.stream().filter(Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    private String scopedBranch(OrganizationMembership m, String requested) {
        String scope = orgContext.readBranchScope(m);
        if (scope != null) return scope;               // branch-scoped member: pinned
        if (requested == null || requested.isBlank()) return null;
        boolean valid = branchRepository.findByOrganizationId(m.getOrganizationId()).stream()
                .anyMatch(b -> b.getId().equals(requested));
        if (!valid) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown branch for organization");
        }
        return requested;
    }

    private boolean branchMatch(String entityBranch, String filter) {
        return filter == null || filter.equals(entityBranch);
    }

    private List<Payment> scopedPayments(String orgId, String branch) {
        if (branch != null) {
            return paymentRepository
                    .findByOrganizationIdAndBranchIdOrderByCreatedAtDesc(orgId, branch,
                            org.springframework.data.domain.Pageable.unpaged())
                    .getContent();
        }
        return paymentRepository.findByOrganizationId(orgId);
    }

    private List<Expense> scopedExpenses(String orgId, String branch) {
        return branch != null
                ? expenseRepository.findByOrganizationIdAndBranchId(orgId, branch)
                : expenseRepository.findByOrganizationId(orgId);
    }

    private List<PayrollEntry> scopedPayroll(String orgId, String branch) {
        return branch != null
                ? payrollRepository.findByOrganizationIdAndBranchId(orgId, branch)
                : payrollRepository.findByOrganizationId(orgId);
    }

    private List<Invoice> scopedInvoices(String orgId, String branch) {
        return branch != null
                ? invoiceRepository.findByOrganizationIdAndBranchId(orgId, branch)
                : invoiceRepository.findByOrganizationId(orgId);
    }

    // ------------------------------------------------------------------
    // Dashboard summary
    // ------------------------------------------------------------------

    @GetMapping("/summary")
    public Map<String, Object> summary(@RequestHeader("X-Org-Id") String orgId,
                                       @RequestParam(required = false) String from,
                                       @RequestParam(required = false) String to,
                                       @RequestParam(name = "branch_id", required = false) String branchId) {
        OrganizationMembership m = orgContext.requireFinance(orgId);
        String branch = scopedBranch(m, branchId);
        ZoneId zone = orgContext.orgZone(orgId);
        Range r = range(from, to);

        List<Payment> payments = scopedPayments(orgId, branch);
        List<Expense> expenses = scopedExpenses(orgId, branch);
        List<PayrollEntry> payroll = scopedPayroll(orgId, branch);
        List<Invoice> invoices = scopedInvoices(orgId, branch);

        // --- Revenue (completed payments in range; refunds subtracted) ---
        List<Payment> completed = payments.stream()
                .filter(p -> "completed".equals(p.getStatus()) && !p.isHistorical())
                .filter(p -> inRange(paymentDate(p, zone), r))
                .toList();
        BigDecimal revenue = sum(completed.stream().map(Payment::getAmount).toList());

        BigDecimal refunds = sum(payments.stream()
                .filter(p -> "refunded".equals(p.getStatus()))
                .filter(p -> inRange(paymentDate(p, zone), r))
                .map(Payment::getAmount).toList());

        // --- Expenses: cash basis = paid_date in range; approved-without-paid
        //     date falls back to expense date (legacy rows predate paid_date).
        List<Expense> expInRange = expenses.stream()
                .filter(e -> !"rejected".equals(e.getStatus()) && e.getCancelledAt() == null)
                .filter(e -> inRange(e.getPaidDate() != null ? e.getPaidDate() : e.getDate(), r))
                .toList();
        BigDecimal totalExpenses = sum(expInRange.stream().map(Expense::getAmount).toList());

        // --- Payroll: staff cost when PAID (paid_at -> local date)
        List<PayrollEntry> paidPayroll = payroll.stream()
                .filter(p -> "paid".equals(p.getStatus()))
                .filter(p -> inRange(p.getPaidAt() != null
                        ? p.getPaidAt().atZone(zone).toLocalDate() : null, r))
                .toList();
        BigDecimal staffCost = sum(paidPayroll.stream().map(PayrollEntry::getNetPay).toList());
        BigDecimal unpaidPayroll = sum(payroll.stream()
                .filter(p -> "draft".equals(p.getStatus()) || "processed".equals(p.getStatus()))
                .map(PayrollEntry::getNetPay).toList());

        BigDecimal net = revenue.subtract(refunds).subtract(totalExpenses).subtract(staffCost);

        // --- Pending receivables ---
        BigDecimal pendingAmount = sum(payments.stream()
                .filter(p -> "pending".equals(p.getStatus()))
                .map(Payment::getAmount).toList());
        long pendingCount = payments.stream().filter(p -> "pending".equals(p.getStatus())).count();

        // Outstanding invoices: total minus verified (completed) payments.
        Map<String, BigDecimal> invoicePaid = payments.stream()
                .filter(p -> "completed".equals(p.getStatus()) && p.getInvoiceId() != null)
                .collect(Collectors.groupingBy(Payment::getInvoiceId,
                        Collectors.reducing(BigDecimal.ZERO, Payment::getAmount, BigDecimal::add)));
        BigDecimal outstandingInvoices = sum(invoices.stream()
                .filter(i -> !"paid".equals(i.getStatus()) && !"cancelled".equals(i.getStatus())
                        && i.getCancelledAt() == null)
                .map(i -> nz(i.getTotal()).subtract(nz(invoicePaid.get(i.getId()))))
                .filter(v -> v.signum() > 0).toList());

        // --- Breakdowns ---
        Map<String, BigDecimal> expenseByCategory = expInRange.stream()
                .collect(Collectors.groupingBy(e -> e.getCategory() == null ? "Other" : e.getCategory(),
                        Collectors.reducing(BigDecimal.ZERO, Expense::getAmount, BigDecimal::add)));
        Map<String, BigDecimal> revenueBySource = completed.stream()
                .collect(Collectors.groupingBy(p -> p.getType() == null ? "other" : p.getType(),
                        Collectors.reducing(BigDecimal.ZERO, Payment::getAmount, BigDecimal::add)));

        // Branch-wise performance (org-wide callers only see the breakdown
        // across branches they can access — scopedBranch already pinned
        // branch-scoped members to their own branch).
        Map<String, Map<String, BigDecimal>> branchPerf = new LinkedHashMap<>();
        Map<String, String> branchNames = branchRepository.findByOrganizationId(orgId).stream()
                .collect(Collectors.toMap(Branch::getId, b -> b.getName() != null ? b.getName() : b.getId()));
        for (Payment p : completed) {
            String b = p.getBranchId() == null ? "org" : p.getBranchId();
            branchPerf.computeIfAbsent(b, k -> new LinkedHashMap<>())
                    .merge("revenue", nz(p.getAmount()), BigDecimal::add);
        }
        for (Expense e : expInRange) {
            String b = e.getBranchId() == null ? "org" : e.getBranchId();
            branchPerf.computeIfAbsent(b, k -> new LinkedHashMap<>())
                    .merge("expenses", nz(e.getAmount()), BigDecimal::add);
        }
        for (PayrollEntry pe : paidPayroll) {
            String b = pe.getBranchId() == null ? "org" : pe.getBranchId();
            branchPerf.computeIfAbsent(b, k -> new LinkedHashMap<>())
                    .merge("payroll", nz(pe.getNetPay()), BigDecimal::add);
        }
        List<Map<String, Object>> branchRows = branchPerf.entrySet().stream().map(en -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("branch_id", "org".equals(en.getKey()) ? null : en.getKey());
            row.put("branch_name", "org".equals(en.getKey()) ? "Head Office" : branchNames.getOrDefault(en.getKey(), en.getKey()));
            BigDecimal rev = nz(en.getValue().get("revenue"));
            BigDecimal exp = nz(en.getValue().get("expenses")).add(nz(en.getValue().get("payroll")));
            row.put("revenue", rev);
            row.put("expenses", exp);
            row.put("net", rev.subtract(exp));
            return row;
        }).sorted(Comparator.comparing(x -> (String) x.get("branch_name"))).toList();

        // --- Monthly trend across the selected range ---
        Map<YearMonth, BigDecimal> revByMonth = new TreeMap<>();
        completed.forEach(p -> {
            LocalDate d = paymentDate(p, zone);
            if (d != null) revByMonth.merge(YearMonth.from(d), nz(p.getAmount()), BigDecimal::add);
        });
        Map<YearMonth, BigDecimal> expByMonth = new TreeMap<>();
        expInRange.forEach(e -> {
            LocalDate d = e.getPaidDate() != null ? e.getPaidDate() : e.getDate();
            if (d != null) expByMonth.merge(YearMonth.from(d), nz(e.getAmount()), BigDecimal::add);
        });
        paidPayroll.forEach(pe -> {
            if (pe.getPaidAt() != null) {
                expByMonth.merge(YearMonth.from(pe.getPaidAt().atZone(zone).toLocalDate()),
                        nz(pe.getNetPay()), BigDecimal::add);
            }
        });
        List<Map<String, Object>> trend = new ArrayList<>();
        YearMonth cursor = YearMonth.from(r.from());
        YearMonth end = YearMonth.from(r.to());
        while (!cursor.isAfter(end)) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("month", cursor.toString());
            row.put("revenue", nz(revByMonth.get(cursor)));
            row.put("expenses", nz(expByMonth.get(cursor)));
            row.put("net", nz(revByMonth.get(cursor)).subtract(nz(expByMonth.get(cursor))));
            trend.add(row);
            cursor = cursor.plusMonths(1);
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("from", r.from().toString());
        out.put("to", r.to().toString());
        out.put("branch_id", branch);
        out.put("currency", "INR");
        out.put("revenue", revenue);
        out.put("refunds", refunds);
        out.put("net_revenue", revenue.subtract(refunds));
        out.put("operating_expenses", totalExpenses);
        out.put("staff_costs", staffCost);
        out.put("net_profit", net);
        out.put("pending_payments_count", pendingCount);
        out.put("pending_payments_amount", pendingAmount);
        out.put("outstanding_invoices", outstandingInvoices);
        out.put("unpaid_payroll", unpaidPayroll);
        out.put("expense_by_category", expenseByCategory);
        out.put("revenue_by_source", revenueBySource);
        out.put("branch_breakdown", branchRows);
        out.put("monthly_trend", trend);
        return out;
    }

    // ------------------------------------------------------------------
    // Profit & Loss — cash basis
    // ------------------------------------------------------------------

    @GetMapping("/pl")
    public Map<String, Object> profitAndLoss(@RequestHeader("X-Org-Id") String orgId,
                                             @RequestParam String from,
                                             @RequestParam String to,
                                             @RequestParam(name = "branch_id", required = false) String branchId) {
        OrganizationMembership m = orgContext.requireFinance(orgId);
        String branch = scopedBranch(m, branchId);
        ZoneId zone = orgContext.orgZone(orgId);
        Range r = range(from, to);

        List<Payment> payments = scopedPayments(orgId, branch);
        List<Expense> expenses = scopedExpenses(orgId, branch);
        List<PayrollEntry> payroll = scopedPayroll(orgId, branch);

        List<Payment> completed = payments.stream()
                .filter(p -> "completed".equals(p.getStatus()) && !p.isHistorical())
                .filter(p -> inRange(paymentDate(p, zone), r)).toList();
        BigDecimal membershipRev = sum(completed.stream()
                .filter(p -> "membership".equals(p.getType())).map(Payment::getAmount).toList());
        BigDecimal invoiceRev = sum(completed.stream()
                .filter(p -> "invoice".equals(p.getType())).map(Payment::getAmount).toList());
        BigDecimal otherRev = sum(completed.stream()
                .filter(p -> !"membership".equals(p.getType()) && !"invoice".equals(p.getType()))
                .map(Payment::getAmount).toList());
        BigDecimal grossRevenue = membershipRev.add(invoiceRev).add(otherRev);
        BigDecimal refunds = sum(payments.stream()
                .filter(p -> "refunded".equals(p.getStatus()))
                .filter(p -> inRange(paymentDate(p, zone), r))
                .map(Payment::getAmount).toList());

        List<Expense> expInRange = expenses.stream()
                .filter(e -> !"rejected".equals(e.getStatus()) && e.getCancelledAt() == null)
                .filter(e -> inRange(e.getPaidDate() != null ? e.getPaidDate() : e.getDate(), r))
                .toList();
        Map<String, BigDecimal> byCategory = expInRange.stream()
                .collect(Collectors.groupingBy(e -> e.getCategory() == null ? "Other" : e.getCategory(),
                        Collectors.reducing(BigDecimal.ZERO, Expense::getAmount, BigDecimal::add)));
        BigDecimal operatingExpenses = sum(byCategory.values());

        BigDecimal staffCosts = sum(payroll.stream()
                .filter(p -> "paid".equals(p.getStatus()))
                .filter(p -> inRange(p.getPaidAt() != null
                        ? p.getPaidAt().atZone(zone).toLocalDate() : null, r))
                .map(PayrollEntry::getNetPay).toList());

        BigDecimal netRevenue = grossRevenue.subtract(refunds);
        BigDecimal netProfit = netRevenue.subtract(operatingExpenses).subtract(staffCosts);
        BigDecimal margin = grossRevenue.signum() > 0
                ? netProfit.multiply(BigDecimal.valueOf(100)).divide(grossRevenue, 2, java.math.RoundingMode.HALF_UP)
                : BigDecimal.ZERO;

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("from", r.from().toString());
        out.put("to", r.to().toString());
        out.put("branch_id", branch);
        out.put("basis", "cash");
        out.put("currency", "INR");
        out.put("revenue", Map.of(
                "membership", membershipRev,
                "invoices", invoiceRev,
                "other", otherRev,
                "gross", grossRevenue));
        out.put("refunds_and_reversals", refunds);
        out.put("net_revenue", netRevenue);
        out.put("operating_expenses", byCategory);
        out.put("total_operating_expenses", operatingExpenses);
        out.put("staff_costs", staffCosts);
        out.put("net_profit", netProfit);
        out.put("profit_margin_pct", margin);
        return out;
    }

    // ------------------------------------------------------------------
    // Employee directory for payroll selection
    // ------------------------------------------------------------------

    @GetMapping("/employees")
    public List<Map<String, Object>> employees(@RequestHeader("X-Org-Id") String orgId,
                                               @RequestParam(required = false) String q,
                                               @RequestParam(name = "type", required = false) String type,
                                               @RequestParam(name = "branch_id", required = false) String branchId) {
        OrganizationMembership m = orgContext.requireFinance(orgId);
        String branch = scopedBranch(m, branchId);
        String needle = q == null ? "" : q.trim().toLowerCase(Locale.ROOT);

        List<Map<String, Object>> out = new ArrayList<>();
        Map<String, String> branchNames = branchRepository.findByOrganizationId(orgId).stream()
                .collect(Collectors.toMap(Branch::getId, b -> b.getName() != null ? b.getName() : b.getId()));

        // Staff: active org memberships in payroll-eligible roles.
        Set<String> staffRoles = Set.of("org_owner", "org_admin", "branch_manager", "staff");
        List<OrganizationMembership> memberships = membershipRepository.findByOrganizationId(orgId).stream()
                .filter(x -> "active".equals(x.getStatus()) && staffRoles.contains(x.getRole()))
                .filter(x -> branch == null || branch.equals(x.getBranchId()) || x.getBranchId() == null)
                .toList();
        Map<String, User> users = userRepository.findAllById(
                memberships.stream().map(OrganizationMembership::getUserId).collect(Collectors.toSet()))
                .stream().collect(Collectors.toMap(User::getId, u -> u));
        for (OrganizationMembership mem : memberships) {
            User u = users.get(mem.getUserId());
            String name = u != null && u.getUsername() != null ? u.getUsername()
                    : u != null ? u.getEmail() : "Unknown";
            String email = u != null ? u.getEmail() : null;
            if (!needle.isEmpty()
                    && !(name != null && name.toLowerCase(Locale.ROOT).contains(needle))
                    && !(email != null && email.toLowerCase(Locale.ROOT).contains(needle))) {
                continue;
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("employee_id", mem.getUserId());
            row.put("employee_name", name);
            row.put("employee_type", "staff");
            row.put("role", mem.getRole());
            row.put("branch_id", mem.getBranchId());
            row.put("branch_name", mem.getBranchId() == null ? "Head Office"
                    : branchNames.getOrDefault(mem.getBranchId(), mem.getBranchId()));
            row.put("email", email);
            row.put("status", "active");
            out.add(row);
        }

        // Trainers.
        List<Trainer> trainers = (branch != null
                ? trainerRepository.findByOrganizationIdAndBranchId(orgId, branch)
                : trainerRepository.findByOrganizationId(orgId));
        for (Trainer t : trainers) {
            if ("terminated".equalsIgnoreCase(t.getStatus()) || "inactive".equalsIgnoreCase(t.getStatus())) {
                continue;
            }
            String name = t.getName() != null ? t.getName() : "Trainer";
            if (!needle.isEmpty()
                    && !name.toLowerCase(Locale.ROOT).contains(needle)
                    && !(t.getEmail() != null && t.getEmail().toLowerCase(Locale.ROOT).contains(needle))
                    && !(t.getPhone() != null && t.getPhone().contains(needle))) {
                continue;
            }
            Map<String, Object> row = new LinkedHashMap<>();
            // Prefer the linked user id so payroll employee_id stays a user id
            // when the trainer has portal access; fall back to trainer id.
            row.put("employee_id", t.getUserId() != null ? t.getUserId() : t.getId());
            row.put("employee_name", name);
            row.put("employee_type", "trainer");
            row.put("role", "trainer");
            row.put("branch_id", t.getBranchId());
            row.put("branch_name", t.getBranchId() == null ? "Head Office"
                    : branchNames.getOrDefault(t.getBranchId(), t.getBranchId()));
            row.put("email", t.getEmail());
            row.put("phone", t.getPhone());
            row.put("status", t.getStatus());
            out.add(row);
        }

        if (type != null && !type.isBlank()) {
            out = out.stream().filter(e -> type.equals(e.get("employee_type"))).toList();
        }
        return out;
    }
}
