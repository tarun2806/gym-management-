package com.gympro.api;

import com.gympro.api.auth.OrgContextService;
import com.gympro.api.expenses.ExpenseController;
import com.gympro.api.finance.FinanceController;
import com.gympro.api.model.*;
import com.gympro.api.payroll.PayrollController;
import com.gympro.api.repository.*;
import com.gympro.api.security.AppUserPrincipal;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Finance module: dashboard aggregation, cash-basis P&L, employee directory,
 * payroll calculation/uniqueness, expense lifecycle. Mocked repos — verifies
 * scoping, math and transitions without a database.
 */
class FinanceModuleTest {

    private PaymentRepository paymentRepo;
    private ExpenseRepository expenseRepo;
    private PayrollEntryRepository payrollRepo;
    private InvoiceRepository invoiceRepo;
    private OrganizationMembershipRepository membershipRepo;
    private UserRepository userRepo;
    private TrainerRepository trainerRepo;
    private BranchRepository branchRepo;
    private SystemLogRepository logRepo;
    private OrgContextService orgContext;
    private FinanceController finance;
    private PayrollController payrollController;
    private ExpenseController expenseController;

    @BeforeEach
    void setUp() {
        paymentRepo = mock(PaymentRepository.class);
        expenseRepo = mock(ExpenseRepository.class);
        payrollRepo = mock(PayrollEntryRepository.class);
        invoiceRepo = mock(InvoiceRepository.class);
        membershipRepo = mock(OrganizationMembershipRepository.class);
        userRepo = mock(UserRepository.class);
        trainerRepo = mock(TrainerRepository.class);
        branchRepo = mock(BranchRepository.class);
        logRepo = mock(SystemLogRepository.class);
        orgContext = new OrgContextService(membershipRepo, branchRepo,
                mock(OrganizationRepository.class),
                mock(OrganizationSubscriptionRepository.class),
                mock(com.gympro.api.subscription.SubscriptionService.class));
        finance = new FinanceController(orgContext, paymentRepo, expenseRepo,
                payrollRepo, invoiceRepo, membershipRepo, userRepo, trainerRepo, branchRepo);
        payrollController = new PayrollController(payrollRepo, membershipRepo,
                trainerRepo, userRepo, logRepo, orgContext);
        expenseController = new ExpenseController(expenseRepo, logRepo, orgContext);

        lenient().when(paymentRepo.findByOrganizationId(anyString())).thenReturn(List.of());
        lenient().when(expenseRepo.findByOrganizationId(anyString())).thenReturn(List.of());
        lenient().when(payrollRepo.findByOrganizationId(anyString())).thenReturn(List.of());
        lenient().when(invoiceRepo.findByOrganizationId(anyString())).thenReturn(List.of());
        lenient().when(membershipRepo.findByOrganizationId(anyString())).thenReturn(List.of());
        lenient().when(trainerRepo.findByOrganizationId(anyString())).thenReturn(List.of());
        lenient().when(branchRepo.findByOrganizationId(anyString())).thenReturn(List.of());
    }

    @AfterEach
    void tearDown() { SecurityContextHolder.clearContext(); }

    private void login(String uid, String orgId, String role) {
        login(uid, orgId, null, role);
    }

    private void login(String uid, String orgId, String branchId, String role) {
        var view = new AppUserPrincipal.OrgMembershipView(orgId, branchId, role, "active");
        var p = new AppUserPrincipal(uid, "u@x.com", List.of(view));
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(p, null, List.of()));
    }

    private static Payment payment(String orgId, String status, String amount,
                                   String type, LocalDate date) {
        Payment p = new Payment();
        p.setId(UUID.randomUUID().toString());
        p.setOrganizationId(orgId);
        p.setAmount(new BigDecimal(amount));
        p.setStatus(status);
        p.setType(type);
        p.setCreatedAt(Instant.now());
        p.setPaidAt(date.atStartOfDay());
        return p;
    }

    private static Expense expense(String orgId, String amount, LocalDate date,
                                   String status, LocalDate paidDate) {
        Expense e = new Expense();
        e.setId(UUID.randomUUID().toString());
        e.setOrganizationId(orgId);
        e.setAmount(new BigDecimal(amount));
        e.setDate(date);
        e.setPaidDate(paidDate);
        e.setStatus(status);
        e.setCreatedAt(Instant.now());
        return e;
    }

    private static PayrollEntry payroll(String orgId, String net, String status) {
        PayrollEntry p = new PayrollEntry();
        p.setId(UUID.randomUUID().toString());
        p.setOrganizationId(orgId);
        p.setNetPay(new BigDecimal(net));
        p.setStatus(status);
        p.setPaidAt("paid".equals(status) ? Instant.now() : null);
        p.setCreatedAt(Instant.now());
        return p;
    }

    private static int statusOf(ThrowingRunnable r) {
        try { r.run(); return 200; }
        catch (ResponseStatusException e) { return e.getStatusCode().value(); }
    }

    @FunctionalInterface
    private interface ThrowingRunnable { void run(); }

    // ── Summary aggregation ────────────────────────────────────────────────

    @Test
    @SuppressWarnings("unchecked")
    void summaryAggregatesRevenueExpensesPayroll() {
        login("owner1", "org1", "org_owner");
        LocalDate today = LocalDate.now();
        when(paymentRepo.findByOrganizationId("org1")).thenReturn(List.of(
                payment("org1", "completed", "1000", "membership", today),
                payment("org1", "completed", "500", "invoice", today),
                payment("org1", "pending", "200", "membership", today),
                payment("org1", "refunded", "100", "membership", today)));
        when(expenseRepo.findByOrganizationId("org1")).thenReturn(List.of(
                expense("org1", "300", today, "approved", today),
                expense("org1", "999", today, "rejected", today)));
        when(payrollRepo.findByOrganizationId("org1")).thenReturn(List.of(
                payroll("org1", "2000", "paid"),
                payroll("org1", "1500", "draft")));

        Map<String, Object> s = finance.summary("org1", today.minusDays(1).toString(),
                today.plusDays(1).toString(), null);

        assertEquals(new BigDecimal("1500"), s.get("revenue"));
        assertEquals(new BigDecimal("100"), s.get("refunds"));
        assertEquals(new BigDecimal("1400"), s.get("net_revenue"));
        assertEquals(new BigDecimal("300"), s.get("operating_expenses"));
        assertEquals(new BigDecimal("2000"), s.get("staff_costs"));
        // 1400 - 300 - 2000 = -900
        assertEquals(new BigDecimal("-900"), s.get("net_profit"));
        assertEquals(1L, s.get("pending_payments_count"));
        assertEquals(new BigDecimal("200"), s.get("pending_payments_amount"));
        assertEquals(new BigDecimal("1500"), s.get("unpaid_payroll"));
    }

    @Test
    void summaryExcludesCancelledExpensesAndPendingPayrollFromProfit() {
        login("owner1", "org1", "org_owner");
        LocalDate today = LocalDate.now();
        Expense cancelled = expense("org1", "700", today, "pending", null);
        cancelled.setCancelledAt(Instant.now());
        when(paymentRepo.findByOrganizationId("org1")).thenReturn(List.of());
        when(expenseRepo.findByOrganizationId("org1")).thenReturn(List.of(cancelled));
        when(payrollRepo.findByOrganizationId("org1")).thenReturn(List.of(
                payroll("org1", "900", "processed")));

        Map<String, Object> s = finance.summary("org1", today.toString(), today.toString(), null);
        assertEquals(BigDecimal.ZERO, s.get("operating_expenses"));
        assertEquals(BigDecimal.ZERO, s.get("staff_costs"));   // processed != paid
        assertEquals(new BigDecimal("900"), s.get("unpaid_payroll"));
        assertEquals(BigDecimal.ZERO, s.get("net_profit"));
    }

    @Test
    void summaryRejectsBadRangeAndNonFinanceRole() {
        login("owner1", "org1", "org_owner");
        assertEquals(400, statusOf(() -> finance.summary("org1", "2025-13-01", "2025-01-01", null)));
        assertEquals(400, statusOf(() -> finance.summary("org1", "2025-02-01", "2025-01-01", null)));
        login("staff1", "org1", "staff");
        assertEquals(403, statusOf(() -> finance.summary("org1",
                LocalDate.now().toString(), LocalDate.now().toString(), null)));
    }

    @Test
    void summaryBranchScopedMemberPinnedToBranch() {
        login("mgr1", "org1", "bA", "branch_manager");
        // branch_manager is not finance — use org_admin pinned to a branch
        login("adm1", "org1", "bA", "org_admin");
        LocalDate today = LocalDate.now();
        when(paymentRepo.findByOrganizationIdAndBranchIdOrderByCreatedAtDesc(
                eq("org1"), eq("bA"), any()))
                .thenReturn(new PageImpl<>(List.of(
                        payment("org1", "completed", "800", "membership", today))));
        when(expenseRepo.findByOrganizationIdAndBranchId("org1", "bA")).thenReturn(List.of());
        when(payrollRepo.findByOrganizationIdAndBranchId("org1", "bA")).thenReturn(List.of());
        when(invoiceRepo.findByOrganizationIdAndBranchId("org1", "bA")).thenReturn(List.of());

        Map<String, Object> s = finance.summary("org1", today.toString(), today.toString(), null);
        assertEquals(new BigDecimal("800"), s.get("revenue"));
        assertEquals("bA", s.get("branch_id"));
    }

    @Test
    void summaryOutstandingInvoicesNetOfPayments() {
        login("owner1", "org1", "org_owner");
        LocalDate today = LocalDate.now();
        Invoice inv = new Invoice();
        inv.setId("inv1");
        inv.setOrganizationId("org1");
        inv.setTotal(new BigDecimal("1000"));
        inv.setStatus("unpaid");
        inv.setIssuedDate(today);
        when(invoiceRepo.findByOrganizationId("org1")).thenReturn(List.of(inv));
        Payment settled = payment("org1", "completed", "400", "invoice", today);
        settled.setInvoiceId("inv1");
        when(paymentRepo.findByOrganizationId("org1")).thenReturn(List.of(settled));

        Map<String, Object> s = finance.summary("org1", today.toString(), today.toString(), null);
        assertEquals(new BigDecimal("600"), s.get("outstanding_invoices"));
    }

    // ── P&L ────────────────────────────────────────────────────────────────

    @Test
    @SuppressWarnings("unchecked")
    void profitAndLossSeparatesRevenueSourcesAndCategories() {
        login("owner1", "org1", "org_owner");
        LocalDate from = LocalDate.now().minusDays(30);
        LocalDate to = LocalDate.now();
        when(paymentRepo.findByOrganizationId("org1")).thenReturn(List.of(
                payment("org1", "completed", "5000", "membership", LocalDate.now()),
                payment("org1", "completed", "2000", "invoice", LocalDate.now()),
                payment("org1", "completed", "500", "pt_package", LocalDate.now()),
                payment("org1", "refunded", "500", "membership", LocalDate.now())));
        Expense rent = expense("org1", "10000", LocalDate.now(), "approved", LocalDate.now());
        rent.setCategory("Rent");
        Expense util = expense("org1", "2000", LocalDate.now(), "approved", LocalDate.now());
        util.setCategory("Utilities");
        when(expenseRepo.findByOrganizationId("org1")).thenReturn(List.of(rent, util));
        when(payrollRepo.findByOrganizationId("org1")).thenReturn(List.of(
                payroll("org1", "30000", "paid")));

        Map<String, Object> pl = finance.profitAndLoss("org1", from.toString(), to.toString(), null);

        Map<String, Object> revenue = (Map<String, Object>) pl.get("revenue");
        assertEquals(new BigDecimal("5000"), revenue.get("membership"));
        assertEquals(new BigDecimal("2000"), revenue.get("invoices"));
        assertEquals(new BigDecimal("500"), revenue.get("other"));
        assertEquals(new BigDecimal("7500"), revenue.get("gross"));
        assertEquals(new BigDecimal("500"), pl.get("refunds_and_reversals"));
        assertEquals(new BigDecimal("7000"), pl.get("net_revenue"));
        assertEquals(new BigDecimal("12000"), pl.get("total_operating_expenses"));
        assertEquals(new BigDecimal("30000"), pl.get("staff_costs"));
        assertEquals(new BigDecimal("-35000"), pl.get("net_profit"));
        assertEquals("cash", pl.get("basis"));

        Map<String, Object> cats = (Map<String, Object>) pl.get("operating_expenses");
        assertEquals(new BigDecimal("10000"), cats.get("Rent"));
        assertEquals(new BigDecimal("2000"), cats.get("Utilities"));
    }

    // ── Employee directory ─────────────────────────────────────────────────

    @Test
    @SuppressWarnings("unchecked")
    void employeesListsStaffAndTrainersWithSearch() {
        login("owner1", "org1", "org_owner");
        OrganizationMembership staffMem = new OrganizationMembership();
        staffMem.setOrganizationId("org1");
        staffMem.setUserId("u-staff");
        staffMem.setRole("staff");
        staffMem.setStatus("active");
        when(membershipRepo.findByOrganizationId("org1")).thenReturn(List.of(staffMem));
        User u = new User();
        u.setId("u-staff");
        u.setUsername("Ravi");
        u.setEmail("ravi@gym.com");
        when(userRepo.findAllById(any())).thenReturn(List.of(u));
        Trainer t = new Trainer();
        t.setId("t1");
        t.setOrganizationId("org1");
        t.setName("Sunita Yoga");
        t.setEmail("sunita@gym.com");
        t.setPhone("99999");
        t.setStatus("Active");
        when(trainerRepo.findByOrganizationId("org1")).thenReturn(List.of(t));

        List<Map<String, Object>> all = finance.employees("org1", null, null, null);
        assertEquals(2, all.size());
        assertTrue(all.stream().anyMatch(e -> "staff".equals(e.get("employee_type"))
                && "u-staff".equals(e.get("employee_id"))));
        assertTrue(all.stream().anyMatch(e -> "trainer".equals(e.get("employee_type"))
                && "t1".equals(e.get("employee_id"))));

        List<Map<String, Object>> trainers = finance.employees("org1", "yoga", "trainer", null);
        assertEquals(1, trainers.size());
        assertEquals("Sunita Yoga", trainers.get(0).get("employee_name"));

        login("m1", "org1", "member");
        assertEquals(403, statusOf(() -> finance.employees("org1", null, null, null)));
    }

    // ── Payroll ────────────────────────────────────────────────────────────

    @Test
    void payrollComputesNetAndResolvesEmployee() {
        login("owner1", "org1", "org_owner");
        OrganizationMembership mem = new OrganizationMembership();
        mem.setOrganizationId("org1");
        mem.setUserId("u1");
        mem.setRole("staff");
        mem.setStatus("active");
        when(membershipRepo.findByOrganizationId("org1")).thenReturn(List.of(mem));
        User u = new User();
        u.setId("u1"); u.setUsername("Asha");
        when(userRepo.findById("u1")).thenReturn(Optional.of(u));
        when(payrollRepo.findByEmployeeIdAndPeriodStartAndPeriodEnd(any(), any(), any()))
                .thenReturn(Optional.empty());
        when(payrollRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));

        PayrollEntry saved = payrollController.create("org1", Map.of(
                "employee_id", "u1", "employee_type", "staff",
                "period_start", "2025-01-01", "period_end", "2025-01-31",
                "base_salary", "20000", "allowances", "2000", "bonuses", "1000",
                "overtime", "500", "deductions", "1500", "advance_adjustments", "1000"));

        // 20000+1000+2000+500 -1500 -1000 = 21000
        assertEquals(0, new BigDecimal("21000").compareTo(saved.getNetPay()));
        assertEquals("Asha", saved.getEmployeeName());   // resolved server-side
        assertEquals("draft", saved.getStatus());
    }

    @Test
    void payrollRejectsUnknownEmployeeAndDuplicatePeriod() {
        login("owner1", "org1", "org_owner");
        when(membershipRepo.findByOrganizationId("org1")).thenReturn(List.of());
        when(trainerRepo.findByOrganizationId("org1")).thenReturn(List.of());

        assertEquals(400, statusOf(() -> payrollController.create("org1", Map.of(
                "employee_id", "ghost", "period_start", "2025-01-01",
                "period_end", "2025-01-31"))));

        // duplicate period
        OrganizationMembership mem = new OrganizationMembership();
        mem.setUserId("u1"); mem.setRole("staff"); mem.setStatus("active");
        mem.setOrganizationId("org1");
        when(membershipRepo.findByOrganizationId("org1")).thenReturn(List.of(mem));
        PayrollEntry existing = payroll("org1", "100", "draft");
        existing.setEmployeeId("u1");
        existing.setPeriodStart(LocalDate.of(2025, 1, 1));
        existing.setPeriodEnd(LocalDate.of(2025, 1, 31));
        when(payrollRepo.findByEmployeeIdAndPeriodStartAndPeriodEnd(
                eq("u1"), eq(LocalDate.of(2025, 1, 1)), eq(LocalDate.of(2025, 1, 31))))
                .thenReturn(Optional.of(existing));
        assertEquals(409, statusOf(() -> payrollController.create("org1", Map.of(
                "employee_id", "u1", "period_start", "2025-01-01",
                "period_end", "2025-01-31"))));
    }

    @Test
    void payrollPayActionStampsAuditAndBlocksSecondPay() {
        login("owner1", "org1", "org_owner");
        PayrollEntry e = payroll("org1", "21000", "processed");
        e.setOrganizationId("org1");
        when(payrollRepo.findById("p1")).thenReturn(Optional.of(e));
        when(payrollRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));

        PayrollEntry paid = payrollController.setStatus("org1", "p1",
                Map.of("status", "paid", "payment_method", "bank", "transaction_reference", "UTR123"));
        assertEquals("paid", paid.getStatus());
        assertNotNull(paid.getPaidAt());
        assertEquals("owner1", paid.getPaidBy());
        assertEquals("UTR123", paid.getTransactionReference());
        verify(logRepo).save(argThat(l -> "PAYROLL_PAID".equals(l.getAction())));

        // second pay → 409
        assertEquals(409, statusOf(() -> payrollController.setStatus("org1", "p1",
                Map.of("status", "paid"))));
    }

    @Test
    void payrollRejectsNegativeAmountsAndBadPeriod() {
        login("owner1", "org1", "org_owner");
        assertEquals(400, statusOf(() -> payrollController.create("org1", Map.of(
                "employee_id", "u1", "period_start", "2025-02-01",
                "period_end", "2025-01-01"))));
        OrganizationMembership mem = new OrganizationMembership();
        mem.setUserId("u1"); mem.setRole("staff"); mem.setStatus("active");
        mem.setOrganizationId("org1");
        when(membershipRepo.findByOrganizationId("org1")).thenReturn(List.of(mem));
        assertEquals(400, statusOf(() -> payrollController.create("org1", Map.of(
                "employee_id", "u1", "period_start", "2025-01-01",
                "period_end", "2025-01-31", "deductions", "-50"))));
    }

    // ── Expenses ───────────────────────────────────────────────────────────

    @Test
    void expensePayThenCancelRulesAndAudit() {
        login("owner1", "org1", "org_owner");
        Expense e = expense("org1", "500", LocalDate.now(), "approved", null);
        e.setOrganizationId("org1");
        when(expenseRepo.findById("e1")).thenReturn(Optional.of(e));
        when(expenseRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));

        // cancel unpaid with reason → ok
        Map<String, Object> cancelled = expenseController.cancel("org1", "e1",
                Map.of("reason", "duplicate entry"));
        assertEquals("cancelled", cancelled.get("payment_status"));
        verify(logRepo).save(argThat(l -> "EXPENSE_CANCELLED".equals(l.getAction())));

        // paid expense cannot be cancelled
        Expense paid = expense("org1", "500", LocalDate.now(), "approved", LocalDate.now());
        paid.setOrganizationId("org1");
        when(expenseRepo.findById("e2")).thenReturn(Optional.of(paid));
        assertEquals(409, statusOf(() -> expenseController.cancel("org1", "e2",
                Map.of("reason", "x"))));

        // pay requires approval path; unpaid expense can be paid
        Expense unapproved = expense("org1", "300", LocalDate.now(), "pending", null);
        unapproved.setOrganizationId("org1");
        when(expenseRepo.findById("e3")).thenReturn(Optional.of(unapproved));
        Map<String, Object> paidView = expenseController.pay("org1", "e3",
                Map.of("payment_reference", "UTR999"));
        assertEquals("paid", paidView.get("payment_status"));
        verify(logRepo).save(argThat(l -> "EXPENSE_PAID".equals(l.getAction())));

        // double-pay rejected
        assertEquals(409, statusOf(() -> expenseController.pay("org1", "e3", Map.of())));
    }

    @Test
    void expenseCancelRequiresReason() {
        login("owner1", "org1", "org_owner");
        Expense e = expense("org1", "100", LocalDate.now(), "pending", null);
        e.setOrganizationId("org1");
        when(expenseRepo.findById("e1")).thenReturn(Optional.of(e));
        assertEquals(400, statusOf(() -> expenseController.cancel("org1", "e1", Map.of())));
        assertEquals(400, statusOf(() -> expenseController.cancel("org1", "e1",
                Map.of("reason", "  "))));
    }

    @Test
    void expenseListFiltersByPaymentStatus() {
        login("owner1", "org1", "org_owner");
        LocalDate today = LocalDate.now();
        Expense paid = expense("org1", "100", today, "approved", today);
        paid.setCategory("Rent");
        Expense unpaid = expense("org1", "200", today, "approved", null);
        unpaid.setCategory("Utilities");
        when(expenseRepo.findByOrganizationId("org1")).thenReturn(List.of(paid, unpaid));

        List<Map<String, Object>> paidOnly = expenseController.list("org1",
                null, null, null, "paid", null);
        assertEquals(1, paidOnly.size());
        assertEquals("Rent", paidOnly.get(0).get("category"));

        List<Map<String, Object>> byCat = expenseController.list("org1",
                null, null, "utilities", null, null);
        assertEquals(1, byCat.size());
        assertEquals("unpaid", byCat.get(0).get("payment_status"));
    }

    // ── Tenant isolation ───────────────────────────────────────────────────

    @Test
    void financeRejectsCrossOrgAndNonFinance() {
        login("owner1", "org1", "org_owner");
        Expense foreign = expense("org2", "100", LocalDate.now(), "pending", null);
        when(expenseRepo.findById("eX")).thenReturn(Optional.of(foreign));
        assertEquals(404, statusOf(() -> expenseController.pay("org1", "eX", Map.of())));

        PayrollEntry foreignPayroll = payroll("org2", "100", "draft");
        when(payrollRepo.findById("pX")).thenReturn(Optional.of(foreignPayroll));
        assertEquals(404, statusOf(() -> payrollController.setStatus("org1", "pX",
                Map.of("status", "processed"))));

        login("tr1", "org1", "trainer");
        assertEquals(403, statusOf(() -> finance.summary("org1",
                LocalDate.now().toString(), LocalDate.now().toString(), null)));
        assertEquals(403, statusOf(() -> expenseController.list("org1",
                null, null, null, null, null)));
    }
}
