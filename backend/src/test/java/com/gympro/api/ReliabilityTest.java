package com.gympro.api;

import com.gympro.api.auth.OrgContextService;
import com.gympro.api.mail.EmailService;
import com.gympro.api.members.MemberController;
import com.gympro.api.model.Member;
import com.gympro.api.model.MemberSubscription;
import com.gympro.api.model.MembershipPlan;
import com.gympro.api.model.Organization;
import com.gympro.api.model.OrganizationMembership;
import com.gympro.api.model.Payment;
import com.gympro.api.org.OrgController;
import com.gympro.api.payments.PaymentController;
import com.gympro.api.repository.*;
import com.gympro.api.security.AppUserPrincipal;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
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

/** Phase 6 — payment idempotency, subscription history, org timezone. */
class ReliabilityTest {

    private OrgContextService orgContext;
    private MemberRepository memberRepo;
    private PaymentRepository paymentRepo;
    private MemberSubscriptionRepository subRepo;
    private MembershipPlanRepository planRepo;
    private OrganizationRepository orgRepo;
    private BranchRepository branchRepo;

    private void login(String orgId, String branchId, String role) {
        var view = new AppUserPrincipal.OrgMembershipView(orgId, branchId, role, "active");
        var p = new AppUserPrincipal("uid1", "a@b.c", List.of(view));
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(p, null, List.of()));
    }

    @BeforeEach
    void setUp() {
        memberRepo = mock(MemberRepository.class);
        paymentRepo = mock(PaymentRepository.class);
        subRepo = mock(MemberSubscriptionRepository.class);
        planRepo = mock(MembershipPlanRepository.class);
        orgRepo = mock(OrganizationRepository.class);
        branchRepo = mock(BranchRepository.class);
        orgContext = new OrgContextService(
                mock(OrganizationMembershipRepository.class), branchRepo, orgRepo,
                mock(OrganizationSubscriptionRepository.class),
                mock(com.gympro.api.subscription.SubscriptionService.class));
    }

    @AfterEach
    void tearDown() { SecurityContextHolder.clearContext(); }

    // ── Payment idempotency ────────────────────────────────────────────────

    @Test
    void sameIdempotencyKeyReplaysExistingPayment() {
        login("org1", null, "org_admin");
        when(paymentRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        var c = new PaymentController(paymentRepo, memberRepo, orgContext);
        var body = Map.<String, Object>of("amount", "500", "idempotency_key", "k1");

        Payment first = c.create("org1", null, body);
        // Replay: repository now returns the stored row.
        when(paymentRepo.findByOrganizationIdAndIdempotencyKey("org1", "k1"))
                .thenReturn(Optional.of(first));
        Payment second = c.create("org1", null, body);

        assertSame(first, second);
        verify(paymentRepo, times(1)).save(any());
    }

    @Test
    void sameKeyDifferentPayloadConflicts() {
        login("org1", null, "org_admin");
        Payment stored = new Payment();
        stored.setOrganizationId("org1");
        stored.setRequestHash("different-hash");
        stored.setIdempotencyKey("k1");
        when(paymentRepo.findByOrganizationIdAndIdempotencyKey("org1", "k1"))
                .thenReturn(Optional.of(stored));
        var c = new PaymentController(paymentRepo, memberRepo, orgContext);
        var body = Map.<String, Object>of("amount", "999", "idempotency_key", "k1");
        assertEquals(409, assertThrows(ResponseStatusException.class,
                () -> c.create("org1", null, body)).getStatusCode().value());
        verify(paymentRepo, never()).save(any());
    }

    // ── Subscription history ────────────────────────────────────────────────

    @Test
    void memberCreateWithPlanRecordsSubscription() {
        login("org1", null, "org_admin");
        when(memberRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        MembershipPlan plan = new MembershipPlan();
        plan.setId("pl1"); plan.setOrganizationId("org1");
        plan.setPrice(new BigDecimal("1999")); plan.setCurrency("INR");
        when(planRepo.findById("pl1")).thenReturn(Optional.of(plan));

        var c = new MemberController(memberRepo,
                mock(MemberInvitationRepository.class), orgContext,
                mock(EmailService.class), subRepo, planRepo,
                mock(TrainerRepository.class), mock(com.gympro.api.members.MemberLifecycleService.class));
        var body = Map.<String, Object>of(
                "name", "Asha", "plan_id", "pl1", "plan_name", "Monthly",
                "start_date", "2026-12-01", "expiry_date", "2027-01-01");
        c.create("org1", body);

        ArgumentCaptor<MemberSubscription> cap = ArgumentCaptor.forClass(MemberSubscription.class);
        verify(subRepo).save(cap.capture());
        MemberSubscription s = cap.getValue();
        assertEquals("pl1", s.getPlanId());
        assertEquals(0, new BigDecimal("1999").compareTo(s.getPrice()));
        assertEquals("active", s.getStatus());
        assertEquals(LocalDate.of(2027, 1, 1), s.getEndDate());
    }

    @Test
    void memberPlanChangeCancelsPreviousSubscription() {
        login("org1", null, "org_admin");
        Member existing = new Member();
        existing.setId("mem1"); existing.setOrganizationId("org1");
        existing.setPlanId("old-plan"); existing.setStatus("Active");
        when(memberRepo.findById("mem1")).thenReturn(Optional.of(existing));
        when(memberRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        MemberSubscription prev = new MemberSubscription();
        prev.setId("sub-old"); prev.setStatus("active");
        when(subRepo.findFirstByMemberIdAndStatusOrderByCreatedAtDesc("mem1", "active"))
                .thenReturn(Optional.of(prev));
        MembershipPlan newPlan = new MembershipPlan();
        newPlan.setId("new-plan"); newPlan.setOrganizationId("org1");
        when(planRepo.findById("new-plan")).thenReturn(Optional.of(newPlan));

        var c = new MemberController(memberRepo,
                mock(MemberInvitationRepository.class), orgContext,
                mock(EmailService.class), subRepo, planRepo,
                mock(TrainerRepository.class), mock(com.gympro.api.members.MemberLifecycleService.class));
        c.update("org1", "mem1", Map.of("plan_id", "new-plan"));

        assertEquals("cancelled", prev.getStatus());
        verify(subRepo, times(2)).save(any()); // cancel + new record
    }

    // ── Organization timezone ───────────────────────────────────────────────

    @Test
    void orgUpdateRejectsInvalidTimezone() {
        login("org1", null, "org_owner");
        Organization o = new Organization();
        o.setId("org1");
        when(orgRepo.findById("org1")).thenReturn(Optional.of(o));
        var c = new OrgController(orgRepo, branchRepo,
                mock(OrganizationMembershipRepository.class),
                mock(UserRepository.class), orgContext,
                mock(com.gympro.api.plans.MembershipPlanSeedService.class));
        assertEquals(400, assertThrows(ResponseStatusException.class,
                () -> c.updateOrganization("org1", Map.of("timezone", "Mars/Olympus")))
                .getStatusCode().value());
    }

    @Test
    void orgZoneFallsBackToKolkata() {
        when(orgRepo.findById("orgX")).thenReturn(Optional.empty());
        assertEquals(java.time.ZoneId.of("Asia/Kolkata"), orgContext.orgZone("orgX"));
        Organization o = new Organization();
        o.setTimezone("America/New_York");
        when(orgRepo.findById("orgY")).thenReturn(Optional.of(o));
        assertEquals(java.time.ZoneId.of("America/New_York"), orgContext.orgZone("orgY"));
    }
}
