package com.gympro.api;

import com.gympro.api.auth.OrgContextService;
import com.gympro.api.memberinvite.MemberSelfController;
import com.gympro.api.members.MemberLifecycleController;
import com.gympro.api.members.MemberLifecycleService;
import com.gympro.api.model.Member;
import com.gympro.api.model.MemberSubscription;
import com.gympro.api.model.MembershipPlan;
import com.gympro.api.model.OrganizationMembership;
import com.gympro.api.model.Payment;
import com.gympro.api.plans.PlanPricing;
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
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Membership lifecycle: assisted purchase, cash/QR payment recording,
 * verification-gated activation, suspension/reactivation, self-service
 * purchase and tenant isolation.
 */
class MemberLifecycleTest {

    private MemberRepository memberRepo;
    private MemberSubscriptionRepository subRepo;
    private MembershipPlanRepository planRepo;
    private PaymentRepository paymentRepo;
    private OrgContextService orgContext;
    private MemberLifecycleService lifecycle;
    private MemberLifecycleController lifecycleController;
    private MemberSelfController selfController;

    @BeforeEach
    void setUp() {
        memberRepo = mock(MemberRepository.class);
        subRepo = mock(MemberSubscriptionRepository.class);
        planRepo = mock(MembershipPlanRepository.class);
        paymentRepo = mock(PaymentRepository.class);
        orgContext = new OrgContextService(mock(OrganizationMembershipRepository.class),
                mock(BranchRepository.class), mock(OrganizationRepository.class),
                mock(OrganizationSubscriptionRepository.class),
                mock(com.gympro.api.subscription.SubscriptionService.class));
        lifecycle = new MemberLifecycleService(memberRepo, subRepo, planRepo, paymentRepo);
        lifecycleController = new MemberLifecycleController(memberRepo, subRepo, planRepo,
                paymentRepo, orgContext, lifecycle, mock(SystemLogRepository.class));
        selfController = new MemberSelfController(memberRepo,
                mock(AttendanceRepository.class), paymentRepo,
                mock(InvoiceRepository.class), mock(WorkoutPlanRepository.class),
                mock(DietPlanRepository.class), mock(GymClassRepository.class),
                mock(ClassBookingRepository.class), subRepo, planRepo, lifecycle, orgContext);
        lenient().when(subRepo.findByMemberIdOrderByCreatedAtDesc(anyString()))
                .thenReturn(List.of());
        lenient().when(subRepo.findByOrganizationIdAndMemberIdOrderByCreatedAtDesc(anyString(), anyString()))
                .thenReturn(List.of());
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
        m.setStatus("Active"); m.setAccountStatus("ACTIVE");
        return m;
    }

    private MembershipPlan plan(String orgId) {
        MembershipPlan p = new MembershipPlan();
        p.setId("pl1"); p.setOrganizationId(orgId); p.setName("Monthly");
        p.setPrice(new BigDecimal("1499")); p.setCurrency("INR");
        p.setStatus("active"); p.setMemberCapacity(1);
        p.setDurationValue(1); p.setDurationUnit("month");
        return p;
    }

    private void stubMember(Member m) { when(memberRepo.findById(m.getId())).thenReturn(Optional.of(m)); }
    private void stubPlan(MembershipPlan p) { when(planRepo.findById(p.getId())).thenReturn(Optional.of(p)); }

    // ── owner-assisted purchase ──────────────────────────────────────────

    @Test void cashPurchaseActivatesImmediately() {
        login("owner1", "org1", "org_owner");
        Member m = member("org1"); stubMember(m);
        MembershipPlan p = plan("org1"); stubPlan(p);
        when(memberRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        when(subRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        when(subRepo.findById(anyString())).thenReturn(Optional.of(new MemberSubscription()));
        when(paymentRepo.save(any())).thenAnswer(i -> i.getArgument(0));

        Map<String, Object> res = lifecycleController.subscribe("org1", null, "m1",
                Map.of("plan_id", "pl1", "payment_method", "cash"));

        Payment pay = (Payment) res.get("payment");
        assertNotNull(pay);
        assertEquals("completed", pay.getStatus());
        assertEquals(0, new BigDecimal("1499").compareTo(pay.getAmount()));
        assertEquals("owner1", pay.getVerifiedBy());
        assertTrue((Boolean) res.get("activated"));
        assertEquals("pl1", m.getPlanId());
        assertEquals("Active", m.getStatus());
        assertNotNull(m.getExpiryDate());
        assertEquals("ACTIVE", m.getAccountStatus());
    }

    @Test void qrPurchaseStaysPendingUntilVerified() {
        login("owner1", "org1", "org_owner");
        Member m = member("org1"); stubMember(m);
        MembershipPlan p = plan("org1"); stubPlan(p);
        when(paymentRepo.save(any())).thenAnswer(i -> i.getArgument(0));

        Map<String, Object> res = lifecycleController.subscribe("org1", null, "m1",
                Map.of("plan_id", "pl1", "payment_method", "qr",
                        "transaction_ref", "UPI123"));

        Payment pay = (Payment) res.get("payment");
        assertEquals("pending", pay.getStatus());
        assertEquals("qr", pay.getPaymentMethod());
        assertEquals("UPI123", pay.getTransactionRef());
        assertFalse((Boolean) res.get("activated"));
        assertNull(m.getPlanId());
        verify(subRepo, never()).save(any());
    }

    @Test void verifyActivatesPendingPaymentOnce() {
        login("owner1", "org1", "org_owner");
        Member m = member("org1"); stubMember(m);
        MembershipPlan p = plan("org1"); stubPlan(p);
        Payment pending = new Payment();
        pending.setId("pay1"); pending.setOrganizationId("org1");
        pending.setMemberId("m1"); pending.setPlanId("pl1");
        pending.setStatus("pending"); pending.setAmount(new BigDecimal("1499"));
        when(paymentRepo.findById("pay1")).thenReturn(Optional.of(pending));
        when(paymentRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        when(memberRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        when(subRepo.save(any())).thenAnswer(i -> i.getArgument(0));

        Map<String, Object> res = lifecycleController.verifyPayment("org1", "pay1",
                Map.of("transaction_ref", "UTR999"));
        assertEquals("completed", pending.getStatus());
        assertEquals("owner1", pending.getVerifiedBy());
        assertEquals("UTR999", pending.getTransactionRef());
        assertTrue((Boolean) res.get("activated"));
        assertNotNull(pending.getMemberSubscriptionId());
        assertEquals("pl1", m.getPlanId());

        // Second verify is a no-op — no duplicate subscription.
        Map<String, Object> again = lifecycleController.verifyPayment("org1", "pay1", null);
        assertEquals(Boolean.TRUE, again.get("already_verified"));
        verify(subRepo, times(1)).save(any());
    }

    // ── suspension / reactivation ────────────────────────────────────────

    @Test void suspendBlocksAccessAndReactivationRequiresValidMembership() {
        login("admin1", "org1", "org_admin");
        Member m = member("org1");
        m.setExpiryDate(LocalDate.now().minusDays(3)); // expired
        stubMember(m);
        when(memberRepo.save(any())).thenAnswer(i -> i.getArgument(0));

        Member s = lifecycleController.suspend("org1", "m1", Map.of("reason", "dues"));
        assertEquals("SUSPENDED", s.getAccountStatus());
        assertEquals("Suspended", s.getStatus());
        assertEquals("dues", s.getSuspensionReason());

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> lifecycleController.reactivate("org1", "m1"));
        assertEquals(409, ex.getStatusCode().value());
    }

    @Test void reactivateRestoresValidMember() {
        login("admin1", "org1", "org_admin");
        Member m = member("org1");
        m.setAccountStatus("SUSPENDED"); m.setStatus("Suspended");
        m.setExpiryDate(LocalDate.now().plusDays(10));
        stubMember(m);
        when(memberRepo.save(any())).thenAnswer(i -> i.getArgument(0));

        Member r = lifecycleController.reactivate("org1", "m1");
        assertEquals("ACTIVE", r.getAccountStatus());
        assertEquals("Active", r.getStatus());
        assertNull(r.getSuspensionReason());
    }

    // ── member self-service ──────────────────────────────────────────────

    @Test void selfPurchaseIsPendingWithServerSidePrice() {
        login("mem1", "org1", "member");
        Member m = member("org1"); m.setUserId("mem1");
        when(memberRepo.findByUserId("mem1")).thenReturn(Optional.of(m));
        MembershipPlan p = plan("org1");
        p.setDiscountPrice(new BigDecimal("999"));
        p.setOfferStartAt(java.time.Instant.now().minusSeconds(3600));
        p.setOfferEndAt(java.time.Instant.now().plusSeconds(3600));
        stubPlan(p);
        when(paymentRepo.save(any())).thenAnswer(i -> i.getArgument(0));

        Map<String, Object> res = selfController.purchase(
                Map.of("plan_id", "pl1", "payment_method", "upi"));
        assertEquals("pending", res.get("status"));
        assertEquals(0, new BigDecimal("999").compareTo((BigDecimal) res.get("amount")));
        assertEquals(0, PlanPricing.payablePrice(p, java.time.Instant.now())
                .compareTo((BigDecimal) res.get("payable_price")));
    }

    @Test void suspendedMemberCanStillRequestRenewalPayment() {
        login("mem1", "org1", "member");
        Member m = member("org1"); m.setUserId("mem1");
        m.setAccountStatus("SUSPENDED"); m.setStatus("Suspended");
        when(memberRepo.findByUserId("mem1")).thenReturn(Optional.of(m));
        MembershipPlan p = plan("org1"); stubPlan(p);
        when(paymentRepo.save(any())).thenAnswer(i -> i.getArgument(0));

        Map<String, Object> res = selfController.purchase(
                Map.of("plan_id", "pl1", "payment_method", "upi"));
        assertEquals("pending", res.get("status"));
        // Gym features stay blocked while billing stays open.
        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> selfController.classes());
        assertEquals(403, ex.getStatusCode().value());
    }

    @Test void suspendedMemberKeepsBillingVisibility() {
        login("mem1", "org1", "member");
        Member m = member("org1"); m.setUserId("mem1");
        m.setAccountStatus("SUSPENDED"); m.setStatus("Suspended");
        m.setExpiryDate(LocalDate.now().plusDays(5));
        when(memberRepo.findByUserId("mem1")).thenReturn(Optional.of(m));

        Map<String, Object> res = selfController.membership();
        assertEquals("SUSPENDED", res.get("account_status"));
        assertEquals("", res.get("suspension_reason"));
        assertTrue((Boolean) res.get("membership_valid"));
    }

    // ── isolation & authorization ────────────────────────────────────────

    @Test void crossOrgPlanRejected() {
        login("owner1", "org1", "org_owner");
        Member m = member("org1"); stubMember(m);
        MembershipPlan foreign = plan("org2"); stubPlan(foreign);

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> lifecycleController.subscribe("org1", null, "m1",
                        Map.of("plan_id", "pl1", "payment_method", "cash")));
        assertEquals(404, ex.getStatusCode().value());
    }

    @Test void staffCannotRecordFinancialSubscription() {
        login("staff1", "org1", "staff");
        Member m = member("org1"); stubMember(m);
        MembershipPlan p = plan("org1"); stubPlan(p);

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> lifecycleController.subscribe("org1", null, "m1",
                        Map.of("plan_id", "pl1", "payment_method", "cash")));
        assertEquals(403, ex.getStatusCode().value());
    }

    @Test void memberCannotCallLifecycleEndpoints() {
        login("mem1", "org1", "member");
        Member m = member("org1"); stubMember(m);
        MembershipPlan p = plan("org1"); stubPlan(p);
        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> lifecycleController.subscribe("org1", null, "m1",
                        Map.of("plan_id", "pl1", "payment_method", "cash")));
        assertEquals(403, ex.getStatusCode().value());
    }

    @Test void unmappedListsOnlyLegacyTypeWithoutPlan() {
        login("owner1", "org1", "org_owner");
        Member legacy = member("org1"); legacy.setId("m2");
        legacy.setMembershipType("VIP"); legacy.setPlanId(null);
        Member mapped = member("org1"); mapped.setId("m3");
        mapped.setMembershipType("Basic"); mapped.setPlanId("pl1");
        when(memberRepo.findByOrganizationIdOrderByCreatedAtDesc("org1"))
                .thenReturn(List.of(legacy, mapped));

        List<Member> out = lifecycleController.unmapped("org1");
        assertEquals(1, out.size());
        assertEquals("m2", out.get(0).getId());
    }

    // ── reconciliation & historical payments ─────────────────────────────

    @Test void reconciliationClassifiesByPaymentEvidence() {
        login("owner1", "org1", "org_owner");
        Member noPay = member("org1"); noPay.setId("m-no");
        noPay.setExpiryDate(LocalDate.now().plusDays(20));
        Member expired = member("org1"); expired.setId("m-exp");
        expired.setExpiryDate(LocalDate.now().minusDays(2));
        Member pending = member("org1"); pending.setId("m-pen");
        pending.setExpiryDate(LocalDate.now().plusDays(20));
        Member verified = member("org1"); verified.setId("m-ver");
        verified.setExpiryDate(LocalDate.now().plusDays(20));
        when(memberRepo.findByOrganizationIdOrderByCreatedAtDesc("org1"))
                .thenReturn(List.of(noPay, expired, pending, verified));
        Payment pend = new Payment(); pend.setMemberId("m-pen"); pend.setStatus("pending");
        pend.setCreatedAt(java.time.Instant.now());
        Payment done = new Payment(); done.setMemberId("m-ver"); done.setStatus("completed");
        done.setCreatedAt(java.time.Instant.now());
        when(paymentRepo.findByOrganizationId("org1")).thenReturn(List.of(pend, done));

        List<Map<String, Object>> rows = lifecycleController.reconciliation("org1");
        Map<String, String> cls = new java.util.HashMap<>();
        rows.forEach(r -> cls.put((String) r.get("member_id"), (String) r.get("classification")));
        assertEquals("PAYMENT_RECONCILIATION_REQUIRED", cls.get("m-no"));
        assertEquals("MEMBERSHIP_EXPIRED", cls.get("m-exp"));
        assertEquals("PAYMENT_PENDING", cls.get("m-pen"));
        assertEquals("PAYMENT_VERIFIED", cls.get("m-ver"));
    }

    @Test void historicalPaymentIsRecordedButNotRevenueOrActivation() {
        login("owner1", "org1", "org_owner");
        Member m = member("org1"); m.setExpiryDate(LocalDate.now().plusDays(15));
        stubMember(m);
        when(paymentRepo.save(any())).thenAnswer(i -> i.getArgument(0));

        Map<String, Object> res = lifecycleController.historicalPayment("org1", "m1",
                Map.of("amount", "1200", "paid_at", "2025-11-01",
                        "payment_method", "cash", "transaction_ref", "RCP-77",
                        "notes", "paid at old gym desk"));
        Payment p = (Payment) res.get("payment");
        assertTrue(p.isHistorical());
        assertEquals("completed", p.getStatus());
        assertEquals("RCP-77", p.getTransactionRef());
        assertEquals("paid at old gym desk", p.getNote());
        assertNotNull(p.getPaidAt());
        // No subscription created, membership untouched.
        verify(subRepo, never()).save(any());
        verify(memberRepo, never()).save(any());
    }

    @Test void historicalPaymentsExcludedFromCollectedRevenue() {
        login("owner1", "org1", "org_owner");
        Payment hist = new Payment(); hist.setStatus("completed");
        hist.setAmount(new BigDecimal("5000")); hist.setHistorical(true);
        Payment fresh = new Payment(); fresh.setStatus("completed");
        fresh.setAmount(new BigDecimal("1000")); fresh.setPaymentMethod("upi");
        when(paymentRepo.findByOrganizationId("org1")).thenReturn(List.of(hist, fresh));

        Map<String, Object> s = lifecycleController.paymentSummary("org1");
        assertEquals(0, new BigDecimal("1000").compareTo((BigDecimal) s.get("collected")));
        assertEquals(0, new BigDecimal("5000").compareTo((BigDecimal) s.get("historical_total")));
        assertEquals(0, new BigDecimal("1000").compareTo((BigDecimal) s.get("net")));
    }

    @Test void paymentSummarySeparatesCollectedPendingRefunded() {
        login("owner1", "org1", "org_owner");
        Payment done = new Payment(); done.setStatus("completed");
        done.setAmount(new BigDecimal("1000")); done.setPaymentMethod("cash");
        Payment pend = new Payment(); pend.setStatus("pending");
        pend.setAmount(new BigDecimal("500")); pend.setPaymentMethod("qr");
        Payment ref = new Payment(); ref.setStatus("refunded");
        ref.setAmount(new BigDecimal("200")); ref.setPaymentMethod("cash");
        when(paymentRepo.findByOrganizationId("org1")).thenReturn(List.of(done, pend, ref));

        Map<String, Object> s = lifecycleController.paymentSummary("org1");
        assertEquals(0, new BigDecimal("1000").compareTo((BigDecimal) s.get("collected")));
        assertEquals(0, new BigDecimal("500").compareTo((BigDecimal) s.get("pending")));
        assertEquals(0, new BigDecimal("800").compareTo((BigDecimal) s.get("net")));
    }
}
