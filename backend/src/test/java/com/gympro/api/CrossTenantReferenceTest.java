package com.gympro.api;

import com.gympro.api.auth.OrgContextService;
import com.gympro.api.billing.InvoiceController;
import com.gympro.api.mail.EmailService;
import com.gympro.api.members.MemberController;
import com.gympro.api.model.Member;
import com.gympro.api.model.MembershipPlan;
import com.gympro.api.model.Trainer;
import com.gympro.api.pt.PtController;
import com.gympro.api.repository.*;
import com.gympro.api.security.AppUserPrincipal;
import com.gympro.api.training.PlanController;
import com.gympro.api.training.GeminiService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * Phase 9 — cross-tenant reference validation. member_id / trainer_id /
 * plan_id / package_id are global FKs; an unchecked id creates a reference
 * into another org and can leak data through /api/me self-service views.
 */
class CrossTenantReferenceTest {

    private MemberRepository memberRepo;
    private TrainerRepository trainerRepo;
    private MembershipPlanRepository planRepo;
    private PtPackageRepository packageRepo;
    private InvoiceRepository invoiceRepo;
    private PtSessionRepository sessionRepo;
    private WorkoutPlanRepository workoutRepo;
    private DietPlanRepository dietRepo;
    private OrgContextService orgContext;

    private void login(String orgId, String role) {
        var view = new AppUserPrincipal.OrgMembershipView(orgId, null, role, "active");
        var p = new AppUserPrincipal("uid-" + role, "a@b.c", List.of(view));
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(p, null, List.of()));
    }

    @BeforeEach
    void setUp() {
        memberRepo = mock(MemberRepository.class);
        trainerRepo = mock(TrainerRepository.class);
        planRepo = mock(MembershipPlanRepository.class);
        packageRepo = mock(PtPackageRepository.class);
        invoiceRepo = mock(InvoiceRepository.class);
        sessionRepo = mock(PtSessionRepository.class);
        workoutRepo = mock(WorkoutPlanRepository.class);
        dietRepo = mock(DietPlanRepository.class);
        orgContext = new OrgContextService(
                mock(OrganizationMembershipRepository.class), mock(BranchRepository.class),
                mock(OrganizationRepository.class),
                mock(OrganizationSubscriptionRepository.class),
                mock(com.gympro.api.subscription.SubscriptionService.class));
    }

    @AfterEach
    void tearDown() { SecurityContextHolder.clearContext(); }

    private Member orgMember(String orgId) {
        Member m = new Member();
        m.setId("mem-x"); m.setOrganizationId(orgId);
        return m;
    }

    private Trainer orgTrainer(String orgId) {
        Trainer t = new Trainer();
        t.setId("tr-x"); t.setOrganizationId(orgId);
        return t;
    }

    private MembershipPlan orgPlan(String orgId) {
        MembershipPlan p = new MembershipPlan();
        p.setId("pl-x"); p.setOrganizationId(orgId);
        return p;
    }

    private static int statusOf(org.junit.jupiter.api.function.Executable e) {
        try { e.execute(); return 200; }
        catch (ResponseStatusException ex) { return ex.getStatusCode().value(); }
        catch (Throwable t) { return 500; }
    }

    // ── InvoiceController ──────────────────────────────────────────────────

    @Test
    void invoiceRejectsForeignOrgMember() {
        login("org1", "staff");
        when(memberRepo.findById("mem-foreign")).thenReturn(Optional.of(orgMember("org2")));
        var c = new InvoiceController(invoiceRepo, memberRepo, mock(PaymentRepository.class), mock(SystemLogRepository.class), orgContext);
        assertEquals(400, statusOf(() -> c.create("org1",
                Map.of("member_id", "mem-foreign", "amount", "100"))));
        verify(invoiceRepo, never()).save(any());
    }

    @Test
    void invoiceRejectsUnknownMember() {
        login("org1", "staff");
        when(memberRepo.findById("mem-none")).thenReturn(Optional.empty());
        var c = new InvoiceController(invoiceRepo, memberRepo, mock(PaymentRepository.class), mock(SystemLogRepository.class), orgContext);
        assertEquals(400, statusOf(() -> c.create("org1",
                Map.of("member_id", "mem-none", "amount", "100"))));
        verify(invoiceRepo, never()).save(any());
    }

    @Test
    void invoiceAcceptsOrgMember() {
        login("org1", "staff");
        when(memberRepo.findById("mem-1")).thenReturn(Optional.of(orgMember("org1")));
        when(invoiceRepo.findByOrganizationIdAndInvoiceNumber(eq("org1"), any())).thenReturn(Optional.empty());
        when(invoiceRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        var c = new InvoiceController(invoiceRepo, memberRepo, mock(PaymentRepository.class), mock(SystemLogRepository.class), orgContext);
        assertEquals(200, statusOf(() -> c.create("org1",
                Map.of("member_id", "mem-1", "amount", "100",
                        "items", List.of(Map.of("description", "Fee", "quantity", 1, "unit_price", 100))))));
    }

    // ── PlanController ─────────────────────────────────────────────────────

    @Test
    void workoutPlanRejectsForeignOrgMember() {
        login("org1", "trainer");
        when(memberRepo.findById("mem-foreign")).thenReturn(Optional.of(orgMember("org2")));
        var c = new PlanController(workoutRepo, dietRepo, memberRepo, trainerRepo, orgContext, mock(GeminiService.class));
        assertEquals(400, statusOf(() -> c.createWorkout("org1",
                Map.of("member_id", "mem-foreign", "name", "Plan"))));
        verify(workoutRepo, never()).save(any());
    }

    @Test
    void workoutPlanRejectsForeignOrgTrainer() {
        login("org1", "trainer");
        when(trainerRepo.findById("tr-foreign")).thenReturn(Optional.of(orgTrainer("org2")));
        var c = new PlanController(workoutRepo, dietRepo, memberRepo, trainerRepo, orgContext, mock(GeminiService.class));
        assertEquals(400, statusOf(() -> c.createWorkout("org1",
                Map.of("trainer_id", "tr-foreign", "name", "Plan"))));
        verify(workoutRepo, never()).save(any());
    }

    @Test
    void dietPlanRejectsForeignOrgMember() {
        login("org1", "trainer");
        when(memberRepo.findById("mem-foreign")).thenReturn(Optional.of(orgMember("org2")));
        var c = new PlanController(workoutRepo, dietRepo, memberRepo, trainerRepo, orgContext, mock(GeminiService.class));
        assertEquals(400, statusOf(() -> c.createDiet("org1",
                Map.of("member_id", "mem-foreign", "name", "Diet"))));
        verify(dietRepo, never()).save(any());
    }

    // ── PtController ───────────────────────────────────────────────────────

    @Test
    void ptSessionRejectsForeignOrgMember() {
        login("org1", "staff");
        when(memberRepo.findById("mem-foreign")).thenReturn(Optional.of(orgMember("org2")));
        var c = new PtController(packageRepo, sessionRepo, memberRepo, trainerRepo, orgContext);
        assertEquals(400, statusOf(() -> c.createSession("org1",
                Map.of("member_id", "mem-foreign", "trainer_id", "tr-1",
                        "scheduled_date", "2026-01-01"))));
        verify(sessionRepo, never()).save(any());
    }

    @Test
    void ptSessionRejectsForeignOrgPackage() {
        login("org1", "staff");
        when(memberRepo.findById("mem-1")).thenReturn(Optional.of(orgMember("org1")));
        when(trainerRepo.findById("tr-1")).thenReturn(Optional.of(orgTrainer("org1")));
        var foreignPkg = new com.gympro.api.model.PtPackage();
        foreignPkg.setId("pkg-x"); foreignPkg.setOrganizationId("org2");
        when(packageRepo.findById("pkg-x")).thenReturn(Optional.of(foreignPkg));
        var c = new PtController(packageRepo, sessionRepo, memberRepo, trainerRepo, orgContext);
        assertEquals(400, statusOf(() -> c.createSession("org1",
                Map.of("member_id", "mem-1", "trainer_id", "tr-1", "package_id", "pkg-x",
                        "scheduled_date", "2026-01-01"))));
        verify(sessionRepo, never()).save(any());
    }

    // ── MemberController ───────────────────────────────────────────────────

    @Test
    void memberCreateRejectsForeignOrgTrainer() {
        login("org1", "org_admin");
        when(trainerRepo.findById("tr-foreign")).thenReturn(Optional.of(orgTrainer("org2")));
        var c = new MemberController(memberRepo, mock(MemberInvitationRepository.class), orgContext,
                mock(EmailService.class), mock(MemberSubscriptionRepository.class),
                planRepo, trainerRepo, mock(com.gympro.api.members.MemberLifecycleService.class));
        assertEquals(400, statusOf(() -> c.create("org1",
                Map.of("name", "Asha", "trainer_id", "tr-foreign"))));
        verify(memberRepo, never()).save(any());
    }

    @Test
    void memberCreateRejectsForeignOrgPlan() {
        login("org1", "org_admin");
        when(planRepo.findById("pl-foreign")).thenReturn(Optional.of(orgPlan("org2")));
        var c = new MemberController(memberRepo, mock(MemberInvitationRepository.class), orgContext,
                mock(EmailService.class), mock(MemberSubscriptionRepository.class),
                planRepo, trainerRepo, mock(com.gympro.api.members.MemberLifecycleService.class));
        assertEquals(400, statusOf(() -> c.create("org1",
                Map.of("name", "Asha", "plan_id", "pl-foreign"))));
        verify(memberRepo, never()).save(any());
    }

    @Test
    void memberUpdateRejectsForeignOrgPlan() {
        login("org1", "org_admin");
        Member existing = orgMember("org1");
        existing.setId("mem-1");
        when(memberRepo.findById("mem-1")).thenReturn(Optional.of(existing));
        when(planRepo.findById("pl-foreign")).thenReturn(Optional.of(orgPlan("org2")));
        var c = new MemberController(memberRepo, mock(MemberInvitationRepository.class), orgContext,
                mock(EmailService.class), mock(MemberSubscriptionRepository.class),
                planRepo, trainerRepo, mock(com.gympro.api.members.MemberLifecycleService.class));
        assertEquals(400, statusOf(() -> c.update("org1", "mem-1",
                Map.of("plan_id", "pl-foreign"))));
        verify(memberRepo, never()).save(any());
    }

    // ── OrgController branch manager_id ────────────────────────────────────

    @Test
    void branchCreateBlankManagerIdStoredAsNull() {
        login("org1", "org_admin");
        var branchRepo = mock(BranchRepository.class);
        when(branchRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        var c = new com.gympro.api.org.OrgController(
                mock(OrganizationRepository.class), branchRepo,
                mock(OrganizationMembershipRepository.class), mock(UserRepository.class),
                orgContext, mock(com.gympro.api.plans.MembershipPlanSeedService.class));
        var saved = c.createBranch("org1", Map.of("name", "B1", "manager_id", ""));
        assertNull(saved.getManagerId());
    }

    @Test
    void branchCreateRejectsForeignOrgManager() {
        login("org1", "org_admin");
        var membershipRepo = mock(OrganizationMembershipRepository.class);
        var other = new com.gympro.api.model.OrganizationMembership();
        other.setUserId("user-other-org");
        when(membershipRepo.findByOrganizationId("org1")).thenReturn(List.of(other));
        var c = new com.gympro.api.org.OrgController(
                mock(OrganizationRepository.class), mock(BranchRepository.class),
                membershipRepo, mock(UserRepository.class), orgContext,
                mock(com.gympro.api.plans.MembershipPlanSeedService.class));
        assertEquals(400, statusOf(() -> c.createBranch("org1",
                Map.of("name", "B1", "manager_id", "user-foreign"))));
    }

    // ── Same-org references still accepted ─────────────────────────────────

    @Test
    void memberCreateAcceptsOrgTrainerAndPlan() {
        login("org1", "org_admin");
        when(trainerRepo.findById("tr-1")).thenReturn(Optional.of(orgTrainer("org1")));
        when(planRepo.findById("pl-1")).thenReturn(Optional.of(orgPlan("org1")));
        when(memberRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        var c = new MemberController(memberRepo, mock(MemberInvitationRepository.class), orgContext,
                mock(EmailService.class), mock(MemberSubscriptionRepository.class),
                planRepo, trainerRepo, mock(com.gympro.api.members.MemberLifecycleService.class));
        assertEquals(200, statusOf(() -> c.create("org1",
                Map.of("name", "Asha", "trainer_id", "tr-1", "plan_id", "pl-1"))));
    }
}
