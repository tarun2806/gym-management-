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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Payment integrity: duplicate pending-payment prevention, safe pending-only
 * cancellation with audit, verify guards, and summary metrics.
 */
class PaymentCancellationTest {

    private MemberRepository memberRepo;
    private MemberSubscriptionRepository subRepo;
    private MembershipPlanRepository planRepo;
    private PaymentRepository paymentRepo;
    private SystemLogRepository logRepo;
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
        logRepo = mock(SystemLogRepository.class);
        orgContext = new OrgContextService(mock(OrganizationMembershipRepository.class),
                mock(BranchRepository.class), mock(OrganizationRepository.class),
                mock(OrganizationSubscriptionRepository.class),
                mock(com.gympro.api.subscription.SubscriptionService.class));
        lifecycle = new MemberLifecycleService(memberRepo, subRepo, planRepo, paymentRepo);
        lifecycleController = new MemberLifecycleController(memberRepo, subRepo, planRepo,
                paymentRepo, orgContext, lifecycle, logRepo);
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
        p.setId("pl1"); p.setOrganizationId(orgId); p.setName("VIP");
        p.setPrice(new BigDecimal("11999")); p.setCurrency("INR");
        p.setStatus("active"); p.setMemberCapacity(1);
        p.setDurationValue(1); p.setDurationUnit("month");
        return p;
    }

    /** In-memory payment store so dedup lookups see previously "saved" rows. */
    private List<Payment> stubPaymentStore() {
        List<Payment> store = new ArrayList<>();
        when(paymentRepo.save(any())).thenAnswer(i -> {
            Payment p = i.getArgument(0);
            store.removeIf(x -> x.getId().equals(p.getId()));
            store.add(p);
            return p;
        });
        when(paymentRepo.findPendingForMemberPlan(anyString(), anyString(), anyString()))
                .thenAnswer(i -> store.stream()
                        .filter(x -> "pending".equals(x.getStatus())
                                && i.getArgument(0).equals(x.getOrganizationId())
                                && i.getArgument(1).equals(x.getMemberId())
                                && i.getArgument(2).equals(x.getPlanId()))
                        .toList());
        when(paymentRepo.findByOrganizationIdAndIdempotencyKey(anyString(), anyString()))
                .thenAnswer(i -> store.stream()
                        .filter(x -> i.getArgument(0).equals(x.getOrganizationId())
                                && i.getArgument(1).equals(x.getIdempotencyKey()))
                        .findFirst());
        return store;
    }

    // ── duplicate prevention ─────────────────────────────────────────────

    @Test void repeatedSelfPurchaseReturnsSamePendingPayment() {
        login("mem1", "org1", "member");
        Member m = member("org1"); m.setUserId("mem1");
        when(memberRepo.findByUserId("mem1")).thenReturn(Optional.of(m));
        MembershipPlan p = plan("org1");
        when(planRepo.findById("pl1")).thenReturn(Optional.of(p));
        List<Payment> store = stubPaymentStore();

        Map<String, Object> first = selfController.purchase(
                Map.of("plan_id", "pl1", "payment_method", "upi"));
        Map<String, Object> second = selfController.purchase(
                Map.of("plan_id", "pl1", "payment_method", "upi"));

        assertEquals(first.get("payment_id"), second.get("payment_id"));
        assertEquals(1, store.size());
        assertEquals("pending", store.get(0).getStatus());
    }

    @Test void sameIdempotencyKeyReplaysOriginalPayment() {
        login("mem1", "org1", "member");
        Member m = member("org1"); m.setUserId("mem1");
        when(memberRepo.findByUserId("mem1")).thenReturn(Optional.of(m));
        MembershipPlan p = plan("org1");
        when(planRepo.findById("pl1")).thenReturn(Optional.of(p));
        List<Payment> store = stubPaymentStore();

        Map<String, Object> first = selfController.purchase(
                Map.of("plan_id", "pl1", "payment_method", "upi", "idempotency_key", "k-1"));
        Map<String, Object> second = selfController.purchase(
                Map.of("plan_id", "pl1", "payment_method", "upi", "idempotency_key", "k-1"));

        assertEquals(first.get("payment_id"), second.get("payment_id"));
        assertEquals(1, store.size());
        assertEquals("k-1", store.get(0).getIdempotencyKey());
    }

    @Test void legitimateNewPurchaseAllowedAfterPendingIsCancelled() {
        login("mem1", "org1", "member");
        Member m = member("org1"); m.setUserId("mem1");
        when(memberRepo.findByUserId("mem1")).thenReturn(Optional.of(m));
        MembershipPlan p = plan("org1");
        when(planRepo.findById("pl1")).thenReturn(Optional.of(p));
        List<Payment> store = stubPaymentStore();

        selfController.purchase(Map.of("plan_id", "pl1", "payment_method", "upi"));
        // Owner cancels the pending duplicate, then the member can re-request.
        Payment pending = store.get(0);
        pending.setStatus("cancelled");
        Map<String, Object> again = selfController.purchase(
                Map.of("plan_id", "pl1", "payment_method", "upi"));

        assertNotEquals(pending.getId(), again.get("payment_id"));
        assertEquals(2, store.size());
    }

    @Test void completedPaymentNeverBlocksNewPurchase() {
        login("owner1", "org1", "org_owner");
        Member m = member("org1");
        when(memberRepo.findById("m1")).thenReturn(Optional.of(m));
        MembershipPlan p = plan("org1");
        when(planRepo.findById("pl1")).thenReturn(Optional.of(p));
        when(memberRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        when(subRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        when(subRepo.findById(anyString())).thenReturn(Optional.of(new MemberSubscription()));
        List<Payment> store = stubPaymentStore();

        // Cash purchase activates immediately (completed) — twice is legitimate.
        lifecycleController.subscribe("org1", null, "m1",
                Map.of("plan_id", "pl1", "payment_method", "cash"));
        lifecycleController.subscribe("org1", null, "m1",
                Map.of("plan_id", "pl1", "payment_method", "cash"));

        assertEquals(2, store.size());
        assertTrue(store.stream().allMatch(x -> "completed".equals(x.getStatus())));
    }

    // ── cancellation ─────────────────────────────────────────────────────

    private Payment pendingPayment() {
        Payment p = new Payment();
        p.setId("pay1"); p.setOrganizationId("org1");
        p.setMemberId("m1"); p.setPlanId("pl1");
        p.setStatus("pending"); p.setAmount(new BigDecimal("11999"));
        return p;
    }

    @Test void cancelPendingPaymentRecordsAuditFields() {
        login("owner1", "org1", "org_owner");
        Payment p = pendingPayment();
        when(paymentRepo.findById("pay1")).thenReturn(Optional.of(p));
        when(paymentRepo.save(any())).thenAnswer(i -> i.getArgument(0));

        Map<String, Object> res = lifecycleController.cancelPayment("org1", "pay1",
                Map.of("reason", "duplicate submission"));

        Payment saved = (Payment) res.get("payment");
        assertEquals("cancelled", saved.getStatus());
        assertEquals("owner1", saved.getCancelledBy());
        assertEquals("duplicate submission", saved.getCancelReason());
        assertNotNull(saved.getCancelledAt());
        // Original record preserved — amount/member untouched.
        assertEquals(0, new BigDecimal("11999").compareTo(saved.getAmount()));
        verify(logRepo).save(argThat((SystemLog l) ->
                "PAYMENT_CANCELLED".equals(l.getAction())
                        && l.getMessage().contains("pay1")));
    }

    @Test void cancelRequiresReason() {
        login("owner1", "org1", "org_owner");
        Payment p = pendingPayment();
        when(paymentRepo.findById("pay1")).thenReturn(Optional.of(p));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> lifecycleController.cancelPayment("org1", "pay1", Map.of()));
        assertEquals(400, ex.getStatusCode().value());
        assertEquals("pending", p.getStatus());
    }

    @Test void completedPaymentCannotBeCancelled() {
        login("owner1", "org1", "org_owner");
        Payment p = pendingPayment();
        p.setStatus("completed");
        when(paymentRepo.findById("pay1")).thenReturn(Optional.of(p));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> lifecycleController.cancelPayment("org1", "pay1",
                        Map.of("reason", "mistake")));
        assertEquals(409, ex.getStatusCode().value());
        assertEquals("completed", p.getStatus());
        assertNull(p.getCancelledAt());
    }

    @Test void cancelledPaymentCannotBeVerified() {
        login("owner1", "org1", "org_owner");
        Payment p = pendingPayment();
        p.setStatus("cancelled");
        p.setCancelledBy("owner1"); p.setCancelReason("dup");
        when(paymentRepo.findById("pay1")).thenReturn(Optional.of(p));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> lifecycleController.verifyPayment("org1", "pay1", null));
        assertEquals(409, ex.getStatusCode().value());
        assertEquals("cancelled", p.getStatus());
        verify(subRepo, never()).save(any());
        verify(memberRepo, never()).save(any());
    }

    @Test void completedPaymentVerifyIsIdempotentNoOp() {
        login("owner1", "org1", "org_owner");
        Payment p = pendingPayment();
        p.setStatus("completed");
        when(paymentRepo.findById("pay1")).thenReturn(Optional.of(p));

        Map<String, Object> res = lifecycleController.verifyPayment("org1", "pay1", null);
        assertEquals(Boolean.TRUE, res.get("already_verified"));
        verify(subRepo, never()).save(any());
    }

    // ── metrics ──────────────────────────────────────────────────────────

    @Test void summarySeparatesCancelledFromPendingAndRevenue() {
        login("owner1", "org1", "org_owner");
        Payment done = new Payment(); done.setStatus("completed");
        done.setAmount(new BigDecimal("6999")); done.setPaymentMethod("upi");
        Payment pend = new Payment(); pend.setStatus("pending");
        pend.setAmount(new BigDecimal("11999")); pend.setPaymentMethod("upi");
        Payment canc = new Payment(); canc.setStatus("cancelled");
        canc.setAmount(new BigDecimal("11999"));
        when(paymentRepo.findByOrganizationId("org1"))
                .thenReturn(List.of(done, pend, canc));

        Map<String, Object> s = lifecycleController.paymentSummary("org1");
        assertEquals(0, new BigDecimal("6999").compareTo((BigDecimal) s.get("collected")));
        assertEquals(0, new BigDecimal("11999").compareTo((BigDecimal) s.get("pending")));
        assertEquals(0, new BigDecimal("11999").compareTo((BigDecimal) s.get("cancelled")));
        // Cancelled never inflates net revenue.
        assertEquals(0, new BigDecimal("6999").compareTo((BigDecimal) s.get("net")));
    }
}
