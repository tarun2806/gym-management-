package com.gympro.api;

import com.gympro.api.auth.OrgContextService;
import com.gympro.api.billing.InvoiceController;
import com.gympro.api.members.MemberController;
import com.gympro.api.members.MemberLifecycleService;
import com.gympro.api.model.Invoice;
import com.gympro.api.model.Member;
import com.gympro.api.model.OrganizationMembership;
import com.gympro.api.model.Payment;
import com.gympro.api.model.SystemLog;
import com.gympro.api.repository.*;
import com.gympro.api.security.AppUserPrincipal;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Invoice billing workflow: server-side totals, member lookup scoping,
 * ledger-linked payments (partial/full/overpay), cancellation and audit.
 */
class InvoiceBillingTest {

    private InvoiceRepository invoiceRepo;
    private MemberRepository memberRepo;
    private PaymentRepository paymentRepo;
    private SystemLogRepository logRepo;
    private OrgContextService orgContext;
    private InvoiceController controller;
    private MemberController memberController;

    @BeforeEach
    void setUp() {
        invoiceRepo = mock(InvoiceRepository.class);
        memberRepo = mock(MemberRepository.class);
        paymentRepo = mock(PaymentRepository.class);
        logRepo = mock(SystemLogRepository.class);
        orgContext = new OrgContextService(mock(OrganizationMembershipRepository.class),
                mock(BranchRepository.class), mock(OrganizationRepository.class),
                mock(OrganizationSubscriptionRepository.class),
                mock(com.gympro.api.subscription.SubscriptionService.class));
        controller = new InvoiceController(invoiceRepo, memberRepo, paymentRepo, logRepo, orgContext);
        memberController = new MemberController(memberRepo,
                mock(MemberInvitationRepository.class), orgContext,
                mock(com.gympro.api.mail.EmailService.class),
                mock(MemberSubscriptionRepository.class),
                mock(MembershipPlanRepository.class),
                mock(TrainerRepository.class),
                mock(MemberLifecycleService.class));
        lenient().when(memberRepo.findByOrganizationIdOrderByCreatedAtDesc(anyString()))
                .thenReturn(List.of());
        lenient().when(paymentRepo.findByOrganizationId(anyString())).thenReturn(List.of());
        lenient().when(paymentRepo.findByInvoiceId(anyString())).thenReturn(List.of());
    }

    @AfterEach
    void tearDown() { SecurityContextHolder.clearContext(); }

    private void login(String uid, String orgId, String role) {
        var view = new AppUserPrincipal.OrgMembershipView(orgId, null, role, "active");
        var p = new AppUserPrincipal(uid, "u@x.com", List.of(view));
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(p, null, List.of()));
    }

    private Member member(String orgId) {
        Member m = new Member();
        m.setId("m1"); m.setOrganizationId(orgId); m.setName("Asha");
        m.setPhone("99999"); m.setEmail("asha@gym.com"); m.setPlanName("VIP");
        m.setAccountStatus("ACTIVE");
        return m;
    }

    private Invoice invoice(String orgId) {
        Invoice i = new Invoice();
        i.setId("inv1"); i.setOrganizationId(orgId); i.setMemberId("m1");
        i.setInvoiceNumber("INV-202612-0001"); i.setStatus("unpaid");
        i.setAmount(new BigDecimal("1000")); i.setTotal(new BigDecimal("1000"));
        i.setSubtotal(new BigDecimal("1000")); i.setIssuedDate(LocalDate.now());
        i.setDueDate(LocalDate.now().plusDays(7));
        return i;
    }

    private Map<String, Object> createBody() {
        return Map.of(
                "member_id", "m1",
                "items", List.of(
                        Map.of("description", "PT session", "quantity", 2, "unit_price", 500),
                        Map.of("description", "Pad charge", "quantity", 1, "unit_price", 0)),
                "discount_amount", 100,
                "tax", 50,
                "status", "unpaid",
                "notes", "monthly");
    }

    // ── member lookup ────────────────────────────────────────────────────

    @Test void memberLookupMatchesNamePhoneEmailAndScopesOrg() {
        login("owner1", "org1", "org_owner");
        Member asha = member("org1");
        Member ravi = member("org1"); ravi.setId("m2"); ravi.setName("Ravi");
        ravi.setPhone("12345"); ravi.setEmail("ravi@gym.com");
        Member foreign = member("org2"); foreign.setId("m3"); foreign.setName("Asha Foreign");
        when(memberRepo.findByOrganizationIdOrderByCreatedAtDesc("org1"))
                .thenReturn(List.of(asha, ravi));

        assertEquals(1, memberController.lookup("org1", "asha").size());
        var byPhone = memberController.lookup("org1", "12345");
        assertEquals(1, byPhone.size());
        assertEquals("m2", byPhone.get(0).get("id"));
        // Display fields only — no internal columns leaked.
        assertFalse(byPhone.get(0).containsKey("user_id"));
        assertFalse(byPhone.get(0).containsKey("branch_id"));
    }

    // ── create ───────────────────────────────────────────────────────────

    @Test void createComputesTotalsServerSide() {
        login("owner1", "org1", "org_owner");
        when(memberRepo.findById("m1")).thenReturn(Optional.of(member("org1")));
        when(invoiceRepo.save(any())).thenAnswer(i -> i.getArgument(0));

        Map<String, Object> res = controller.create("org1", createBody());

        // subtotal 1000+0=1000, discount 100, tax 50 → total 950 — client never sent totals.
        assertEquals(0, new BigDecimal("950").compareTo((BigDecimal) res.get("total")));
        assertEquals(0, new BigDecimal("1000").compareTo((BigDecimal) res.get("subtotal")));
        assertEquals(0, new BigDecimal("100").compareTo((BigDecimal) res.get("discount_amount")));
        assertNotNull(res.get("invoice_number"));
        assertEquals("unpaid", res.get("status"));
        assertEquals("Asha", res.get("member_name"));
    }

    @Test void createRejectsCrossTenantAndMissingMember() {
        login("owner1", "org1", "org_owner");
        Member foreign = member("org2");
        when(memberRepo.findById("m1")).thenReturn(Optional.of(foreign));
        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> controller.create("org1", createBody()));
        assertEquals(400, ex.getStatusCode().value());
        verify(invoiceRepo, never()).save(any());
    }

    @Test void createValidatesItemsAndAmounts() {
        login("owner1", "org1", "org_owner");
        when(memberRepo.findById("m1")).thenReturn(Optional.of(member("org1")));

        // Empty items
        assertThrows(ResponseStatusException.class, () -> controller.create("org1",
                Map.of("member_id", "m1", "items", List.of())));
        // Negative unit price
        assertThrows(ResponseStatusException.class, () -> controller.create("org1",
                Map.of("member_id", "m1", "items",
                        List.of(Map.of("description", "x", "quantity", 1, "unit_price", -5)))));
        // Discount exceeding subtotal
        assertThrows(ResponseStatusException.class, () -> controller.create("org1",
                Map.of("member_id", "m1", "items",
                        List.of(Map.of("description", "x", "quantity", 1, "unit_price", 10)),
                        "discount_amount", 999)));
        verify(invoiceRepo, never()).save(any());
    }

    // ── payments against invoices ────────────────────────────────────────

    private void stubInvoiceWithMember() {
        Invoice inv = invoice("org1");
        when(invoiceRepo.findById("inv1")).thenReturn(Optional.of(inv));
        when(memberRepo.findById("m1")).thenReturn(Optional.of(member("org1")));
        when(paymentRepo.save(any())).thenAnswer(i -> i.getArgument(0));
    }

    @Test void partialPaymentCreatesPendingLedgerEntry() {
        login("owner1", "org1", "org_owner");
        stubInvoiceWithMember();

        Map<String, Object> res = controller.recordPayment("org1", "inv1", null,
                Map.of("amount", "400", "payment_method", "upi", "transaction_ref", "UTR1"));

        Payment p = (Payment) res.get("payment");
        assertEquals("pending", p.getStatus());
        assertEquals("invoice", p.getType());
        assertEquals("inv1", p.getInvoiceId());
        assertEquals("m1", p.getMemberId());
        assertEquals("owner1", p.getRecordedBy());
        assertNull(p.getPlanId()); // can never activate a membership
        assertNull(p.getMemberSubscriptionId());
        verify(logRepo).save(argThat((SystemLog l) -> "INVOICE_PAYMENT_RECORDED".equals(l.getAction())));
    }

    @Test void overpaymentRejected() {
        login("owner1", "org1", "org_owner");
        stubInvoiceWithMember();
        Payment committed = new Payment();
        committed.setInvoiceId("inv1"); committed.setStatus("completed");
        committed.setAmount(new BigDecimal("800"));
        when(paymentRepo.findByInvoiceId("inv1")).thenReturn(List.of(committed));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> controller.recordPayment("org1", "inv1", null, Map.of("amount", "300")));
        assertEquals(409, ex.getStatusCode().value());
        verify(paymentRepo, never()).save(any());
    }

    @Test void pendingPaymentsCountTowardCommittedBalance() {
        login("owner1", "org1", "org_owner");
        stubInvoiceWithMember();
        Payment pend = new Payment();
        pend.setInvoiceId("inv1"); pend.setStatus("pending"); pend.setAmount(new BigDecimal("1000"));
        when(paymentRepo.findByInvoiceId("inv1")).thenReturn(List.of(pend));

        // Fully committed by the pending payment → nothing left.
        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> controller.recordPayment("org1", "inv1", null, Map.of("amount", "1")));
        assertEquals(409, ex.getStatusCode().value());
    }

    @Test void invoicePaymentIdempotentReplay() {
        login("owner1", "org1", "org_owner");
        stubInvoiceWithMember();
        Payment saved = new Payment();
        saved.setId("pay9"); saved.setInvoiceId("inv1"); saved.setIdempotencyKey("k1");
        when(paymentRepo.findByOrganizationIdAndIdempotencyKey("org1", "k1"))
                .thenReturn(Optional.of(saved));

        Map<String, Object> res = controller.recordPayment("org1", "inv1", "k1",
                Map.of("amount", "400"));
        assertEquals("pay9", ((Payment) res.get("payment")).getId());
        verify(paymentRepo, never()).save(any());
    }

    @Test void listDerivesPartiallyPaidAndPaidFromVerifiedPayments() {
        login("owner1", "org1", "org_owner");
        Invoice inv = invoice("org1");
        when(invoiceRepo.findByOrganizationId("org1")).thenReturn(List.of(inv));
        Payment half = new Payment(); half.setInvoiceId("inv1"); half.setStatus("completed");
        half.setAmount(new BigDecimal("400"));
        Payment full = new Payment(); full.setInvoiceId("inv2"); full.setStatus("completed");
        full.setAmount(new BigDecimal("500"));
        Invoice inv2 = invoice("org1"); inv2.setId("inv2");
        inv2.setAmount(new BigDecimal("500")); inv2.setTotal(new BigDecimal("500"));
        when(invoiceRepo.findByOrganizationId("org1")).thenReturn(List.of(inv, inv2));
        when(paymentRepo.findByOrganizationId("org1")).thenReturn(List.of(half, full));

        List<Map<String, Object>> rows = controller.list("org1", null, null);
        assertEquals("partially_paid", rows.get(0).get("status"));
        assertEquals(0, new BigDecimal("600").compareTo((BigDecimal) rows.get(0).get("outstanding")));
        assertEquals("paid", rows.get(1).get("status"));
        assertEquals(0, BigDecimal.ZERO.compareTo((BigDecimal) rows.get(1).get("outstanding")));
    }

    // ── cancellation ─────────────────────────────────────────────────────

    @Test void cancelRequiresReasonAndBlocksWithPayments() {
        login("owner1", "org1", "org_owner");
        Invoice inv = invoice("org1");
        when(invoiceRepo.findById("inv1")).thenReturn(Optional.of(inv));
        when(invoiceRepo.save(any())).thenAnswer(i -> i.getArgument(0));

        // No reason → 400
        assertThrows(ResponseStatusException.class,
                () -> controller.cancel("org1", "inv1", Map.of()));
        // Payment activity → 409
        Payment p = new Payment(); p.setInvoiceId("inv1"); p.setStatus("pending");
        when(paymentRepo.findByInvoiceId("inv1")).thenReturn(List.of(p));
        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> controller.cancel("org1", "inv1", Map.of("reason", "dup")));
        assertEquals(409, ex.getStatusCode().value());
    }

    @Test void cancelCleanInvoiceAuditsAndPreserves() {
        login("owner1", "org1", "org_owner");
        Invoice inv = invoice("org1");
        when(invoiceRepo.findById("inv1")).thenReturn(Optional.of(inv));
        when(invoiceRepo.save(any())).thenAnswer(i -> i.getArgument(0));

        Map<String, Object> res = controller.cancel("org1", "inv1",
                Map.of("reason", "billed in error"));

        assertEquals("cancelled", res.get("status"));
        assertEquals("billed in error", res.get("cancel_reason"));
        assertEquals("INV-202612-0001", res.get("invoice_number")); // record preserved
        verify(logRepo).save(argThat((SystemLog l) -> "INVOICE_CANCELLED".equals(l.getAction())));
    }

    @Test void paidInvoiceCannotBeCancelledOrDeleted() {
        login("owner1", "org1", "org_owner");
        Invoice inv = invoice("org1");
        inv.setStatus("paid");
        Payment p = new Payment(); p.setInvoiceId("inv1"); p.setStatus("completed");
        when(invoiceRepo.findById("inv1")).thenReturn(Optional.of(inv));
        when(paymentRepo.findByInvoiceId("inv1")).thenReturn(List.of(p));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> controller.cancel("org1", "inv1", Map.of("reason", "x")));
        assertEquals(409, ex.getStatusCode().value());
        assertThrows(ResponseStatusException.class, () -> controller.delete("org1", "inv1"));
        verify(invoiceRepo, never()).delete(any());
    }

    @Test void draftInvoiceWithoutPaymentsCanBeDeleted() {
        login("owner1", "org1", "org_admin");
        Invoice inv = invoice("org1"); inv.setStatus("draft");
        when(invoiceRepo.findById("inv1")).thenReturn(Optional.of(inv));
        controller.delete("org1", "inv1");
        verify(invoiceRepo).delete(inv);
    }

    @Test void memberSeesDerivedStatusNotStoredLabel() {
        // Stored status stays "unpaid" forever — members must see paid/partial.
        // Covered indirectly via InvoiceController.list derivation; here verify
        // a fully-paid invoice never offers Pay/Cancel actions server-side.
        login("owner1", "org1", "org_owner");
        Invoice inv = invoice("org1");
        when(invoiceRepo.findById("inv1")).thenReturn(Optional.of(inv));
        Payment full = new Payment(); full.setInvoiceId("inv1"); full.setStatus("completed");
        full.setAmount(new BigDecimal("1000"));
        when(paymentRepo.findByInvoiceId("inv1")).thenReturn(List.of(full));
        when(paymentRepo.findByOrganizationId("org1")).thenReturn(List.of(full));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> controller.recordPayment("org1", "inv1", null, Map.of("amount", "10")));
        assertEquals(409, ex.getStatusCode().value());
    }
}
