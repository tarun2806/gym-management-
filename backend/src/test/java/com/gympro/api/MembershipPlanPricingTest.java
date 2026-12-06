package com.gympro.api;

import com.gympro.api.auth.OrgContextService;
import com.gympro.api.members.MemberController;
import com.gympro.api.model.Member;
import com.gympro.api.model.MemberInvitation;
import com.gympro.api.model.MemberSubscription;
import com.gympro.api.model.MembershipPlan;
import com.gympro.api.model.MembershipPlanTemplate;
import com.gympro.api.model.OrganizationMembership;
import com.gympro.api.plans.MembershipPlanController;
import com.gympro.api.plans.MembershipPlanSeedService;
import com.gympro.api.plans.PlanPricing;
import com.gympro.api.plans.PlanTemplateController;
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
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

/**
 * Membership plan pricing, offers, template library, seeding, customer
 * catalogue visibility and multi-member purchase guard.
 */
class MembershipPlanPricingTest {

    private MembershipPlanRepository planRepo;
    private MemberRepository memberRepo;
    private MemberSubscriptionRepository subRepo;
    private MembershipPlanTemplateRepository templateRepo;
    private OrganizationMembershipRepository memberShipRepo;
    private MemberInvitationRepository inviteRepo;
    private TrainerRepository trainerRepo;
    private SystemLogRepository logRepo;
    private OrgContextService orgContext;
    private MembershipPlanController planController;
    private PlanTemplateController templateController;
    private MembershipPlanSeedService seedService;
    private MemberController memberController;

    @BeforeEach
    void setUp() {
        planRepo = mock(MembershipPlanRepository.class);
        memberRepo = mock(MemberRepository.class);
        subRepo = mock(MemberSubscriptionRepository.class);
        templateRepo = mock(MembershipPlanTemplateRepository.class);
        memberShipRepo = mock(OrganizationMembershipRepository.class);
        inviteRepo = mock(MemberInvitationRepository.class);
        trainerRepo = mock(TrainerRepository.class);
        logRepo = mock(SystemLogRepository.class);
        orgContext = new OrgContextService(memberShipRepo, mock(BranchRepository.class),
                mock(OrganizationRepository.class),
                mock(OrganizationSubscriptionRepository.class),
                mock(com.gympro.api.subscription.SubscriptionService.class));
        planController = new MembershipPlanController(planRepo, memberRepo, subRepo, orgContext);
        templateController = new PlanTemplateController(templateRepo, planRepo, orgContext);
        seedService = new MembershipPlanSeedService(planRepo);
        memberController = new MemberController(memberRepo, inviteRepo, orgContext,
                mock(com.gympro.api.mail.EmailService.class), subRepo, planRepo, trainerRepo, mock(com.gympro.api.members.MemberLifecycleService.class));
    }

    @AfterEach
    void tearDown() { SecurityContextHolder.clearContext(); }

    private void login(String uid, String orgId, String role) {
        var view = new AppUserPrincipal.OrgMembershipView(orgId, null, role, "active");
        var p = new AppUserPrincipal(uid, "u@x.com", List.of(view));
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(p, null, List.of()));
    }

    private MembershipPlan plan(String orgId) {
        var p = new MembershipPlan();
        p.setId("pl1"); p.setOrganizationId(orgId); p.setName("Quarterly");
        p.setPrice(new BigDecimal("3999")); p.setCurrency("INR");
        p.setStatus("active"); p.setMemberCapacity(1);
        p.setCreatedAt(Instant.now());
        return p;
    }

    // ── PlanPricing unit behaviour ──────────────────────────────────────

    @Test void payableIsOriginalWithoutDiscount() {
        var p = plan("org1");
        assertEquals(0, PlanPricing.payablePrice(p, Instant.now())
                .compareTo(new BigDecimal("3999")));
        assertEquals(0, PlanPricing.discountPercent(p, Instant.now()).signum());
        assertFalse(p.isOfferActive());
    }

    @Test void activeOfferAppliesDiscountAndPercent() {
        var p = plan("org1");
        p.setDiscountPrice(new BigDecimal("2999"));
        p.setOfferTitle("Diwali Sale");
        p.setOfferStartAt(Instant.now().minus(1, ChronoUnit.DAYS));
        p.setOfferEndAt(Instant.now().plus(1, ChronoUnit.DAYS));
        assertTrue(p.isOfferActive());
        assertEquals(0, PlanPricing.payablePrice(p, Instant.now())
                .compareTo(new BigDecimal("2999")));
        // 1000 / 3999 * 100 = 25.006… → 25.01
        assertTrue(PlanPricing.discountPercent(p, Instant.now())
                .compareTo(new BigDecimal("25.01")) == 0);
        assertEquals(0, PlanPricing.savings(p, Instant.now())
                .compareTo(new BigDecimal("1000.00")));
    }

    @Test void expiredOfferRevertsToOriginal() {
        var p = plan("org1");
        p.setDiscountPrice(new BigDecimal("2999"));
        p.setOfferEndAt(Instant.now().minus(1, ChronoUnit.HOURS));
        assertFalse(p.isOfferActive());
        assertEquals(0, PlanPricing.payablePrice(p, Instant.now())
                .compareTo(new BigDecimal("3999")));
    }

    @Test void futureOfferDoesNotApplyYet() {
        var p = plan("org1");
        p.setDiscountPrice(new BigDecimal("2999"));
        p.setOfferStartAt(Instant.now().plus(1, ChronoUnit.DAYS));
        assertFalse(p.isOfferActive());
        assertEquals(0, PlanPricing.payablePrice(p, Instant.now())
                .compareTo(new BigDecimal("3999")));
    }

    @Test void discountPriceWithoutDatesIsAlwaysLive() {
        var p = plan("org1");
        p.setDiscountPrice(new BigDecimal("2999")); // no window = always on
        assertTrue(p.isOfferActive());
        assertEquals(0, PlanPricing.payablePrice(p, Instant.now())
                .compareTo(new BigDecimal("2999")));
    }

    // ── Controller validation ───────────────────────────────────────────

    @Test void createRejectsDiscountNotBelowOriginal() {
        login("owner1", "org1", "org_owner");
        var ex = assertThrows(ResponseStatusException.class, () -> planController.create("org1",
                Map.of("name", "X", "price", "3999", "discount_price", "3999")));
        assertEquals(400, ex.getStatusCode().value());
        verify(planRepo, never()).save(any());
    }

    @Test void createRejectsZeroAndNegativePrices() {
        login("owner1", "org1", "org_owner");
        assertEquals(400, assertThrows(ResponseStatusException.class,
                () -> planController.create("org1", Map.of("name", "X", "price", "0")))
                .getStatusCode().value());
        assertEquals(400, assertThrows(ResponseStatusException.class,
                () -> planController.create("org1", Map.of("name", "X", "price", "-5")))
                .getStatusCode().value());
    }

    @Test void createRejectsInvertedOfferWindow() {
        login("owner1", "org1", "org_owner");
        var ex = assertThrows(ResponseStatusException.class, () -> planController.create("org1",
                Map.of("name", "X", "price", "100",
                        "offer_start_at", "2030-01-10T00:00:00Z",
                        "offer_end_at", "2030-01-01T00:00:00Z")));
        assertEquals(400, ex.getStatusCode().value());
    }

    @Test void staffCannotCreateOrEditPlans() {
        login("staff1", "org1", "staff");
        assertEquals(403, assertThrows(ResponseStatusException.class,
                () -> planController.create("org1", Map.of("name", "X", "price", "100")))
                .getStatusCode().value());
        assertEquals(403, assertThrows(ResponseStatusException.class,
                () -> planController.update("org1", "pl1", Map.of("price", "1")))
                .getStatusCode().value());
    }

    @Test void updateCrossOrgPlanRejected() {
        login("owner1", "org1", "org_owner");
        when(planRepo.findById("pl1")).thenReturn(Optional.of(plan("org2")));
        assertEquals(404, assertThrows(ResponseStatusException.class,
                () -> planController.update("org1", "pl1", Map.of("price", "100")))
                .getStatusCode().value());
        verify(planRepo, never()).save(any());
    }

    @Test void updateSavesNewFieldsAndDiscount() {
        login("owner1", "org1", "org_owner");
        var existing = plan("org1");
        when(planRepo.findById("pl1")).thenReturn(Optional.of(existing));
        when(planRepo.save(any())).thenAnswer(i -> i.getArgument(0));

        planController.update("org1", "pl1", Map.of(
                "price", "3999", "discount_price", "2999",
                "offer_title", "Sale", "is_featured", "true",
                "benefits", "[\"A\",\"B\"]", "member_capacity", "1",
                "access_type", "full", "duration_value", "3", "duration_unit", "month"));

        ArgumentCaptor<MembershipPlan> cap = ArgumentCaptor.forClass(MembershipPlan.class);
        verify(planRepo).save(cap.capture());
        MembershipPlan s = cap.getValue();
        assertEquals(0, s.getDiscountPrice().compareTo(new BigDecimal("2999")));
        assertEquals("Sale", s.getOfferTitle());
        assertEquals(Boolean.TRUE, s.getFeatured());
        assertEquals(Integer.valueOf(3), s.getDurationValue());
        assertEquals("month", s.getDurationUnit());
        assertNotNull(s.getUpdatedAt());
    }

    // ── Customer catalogue ──────────────────────────────────────────────

    @Test void catalogShowsOnlyActivePlansForMembers() {
        login("member1", "org1", "member");
        var active = plan("org1");
        var draft = plan("org1"); draft.setId("pl2"); draft.setStatus("draft");
        var inactive = plan("org1"); inactive.setId("pl3"); inactive.setStatus("inactive");
        when(planRepo.findByOrganizationId("org1")).thenReturn(List.of(active, draft, inactive));

        var rows = planController.catalog("org1");
        assertEquals(1, rows.size());
        assertEquals("pl1", rows.get(0).getId());
    }

    @Test void catalogRejectsNonMembers() {
        login("outsider", null, null); // no memberships at all
        var p = new AppUserPrincipal("outsider", "o@x.com", List.of());
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(p, null, List.of()));
        assertEquals(403, assertThrows(ResponseStatusException.class,
                () -> planController.catalog("org1")).getStatusCode().value());
    }

    // ── Template library & import ───────────────────────────────────────

    private MembershipPlanTemplate template() {
        var t = new MembershipPlanTemplate();
        t.setId("tpl1"); t.setCode("monthly"); t.setName("Monthly Membership");
        t.setReferencePrice(new BigDecimal("1499")); t.setCurrency("INR");
        t.setDurationValue(1); t.setDurationUnit("month");
        t.setMemberCapacity(1); t.setAccessType("full");
        t.setBenefits("[\"Gym access\"]"); t.setVersion(3); t.setStatus("active");
        return t;
    }

    @Test void importCreatesIndependentDraftPlan() {
        login("owner1", "org1", "org_owner");
        when(templateRepo.findById("tpl1")).thenReturn(Optional.of(template()));
        when(planRepo.existsByOrganizationIdAndSourceTemplateId("org1", "tpl1")).thenReturn(false);
        when(planRepo.save(any())).thenAnswer(i -> i.getArgument(0));

        var p = templateController.importTemplate("org1", "tpl1");

        assertEquals("draft", p.getStatus());
        assertEquals("tpl1", p.getSourceTemplateId());
        assertEquals(Integer.valueOf(3), p.getSourceTemplateVersion());
        assertEquals("org1", p.getOrganizationId());
        assertEquals(0, p.getPrice().compareTo(new BigDecimal("1499")));
        assertNull(p.getDiscountPrice());
        assertEquals("1 month", p.getDuration());
    }

    @Test void duplicateImportRejected() {
        login("owner1", "org1", "org_owner");
        when(templateRepo.findById("tpl1")).thenReturn(Optional.of(template()));
        when(planRepo.existsByOrganizationIdAndSourceTemplateId("org1", "tpl1")).thenReturn(true);
        var ex = assertThrows(ResponseStatusException.class,
                () -> templateController.importTemplate("org1", "tpl1"));
        assertEquals(409, ex.getStatusCode().value());
        verify(planRepo, never()).save(any());
    }

    @Test void staffCannotImportTemplates() {
        login("staff1", "org1", "staff");
        assertEquals(403, assertThrows(ResponseStatusException.class,
                () -> templateController.importTemplate("org1", "tpl1"))
                .getStatusCode().value());
    }

    // ── Seeding ─────────────────────────────────────────────────────────

    @Test void seedCreatesTenPlansOnce() {
        when(planRepo.countByOrganizationId("org-new")).thenReturn(0L);
        when(planRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        int n = seedService.seedIfEmpty("org-new");
        assertEquals(10, n);
        verify(planRepo, times(10)).save(argThat((MembershipPlan p) ->
                "org-new".equals(p.getOrganizationId()) && "active".equals(p.getStatus())));
        // second run: org now has plans → no-op
        when(planRepo.countByOrganizationId("org-new")).thenReturn(10L);
        assertEquals(0, seedService.seedIfEmpty("org-new"));
        verify(planRepo, times(10)).save(any());
    }

    // ── Multi-member purchase guard + price snapshot ────────────────────

    @Test void multiMemberPlanCannotBeAssignedToSingleMember() {
        login("staff1", "org1", "staff");
        var family = plan("org1");
        family.setMemberCapacity(4);
        when(planRepo.findById("pl1")).thenReturn(Optional.of(family));
        var ex = assertThrows(ResponseStatusException.class,
                () -> memberController.create("org1", Map.of(
                        "name", "Mem", "plan_id", "pl1")));
        assertEquals(400, ex.getStatusCode().value());
        verify(memberRepo, never()).save(any());
    }

    @Test void subscriptionSnapshotStoresPayableAndDiscount() {
        login("staff1", "org1", "staff");
        var discounted = plan("org1");
        discounted.setDiscountPrice(new BigDecimal("2999"));
        discounted.setOfferTitle("Sale");
        discounted.setOfferStartAt(Instant.now().minus(1, ChronoUnit.DAYS));
        discounted.setOfferEndAt(Instant.now().plus(1, ChronoUnit.DAYS));
        when(planRepo.findById("pl1")).thenReturn(Optional.of(discounted));

        var member = new Member();
        member.setId("mem1"); member.setOrganizationId("org1");
        member.setName("Mem"); member.setStatus("Active");
        member.setPlanId("pl1"); member.setPlanName("Quarterly");
        member.setExpiryDate(java.time.LocalDate.now().plusMonths(3));
        when(memberRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        when(subRepo.findByOrganizationIdAndMemberIdOrderByCreatedAtDesc("org1", "mem1"))
                .thenReturn(List.of());
        when(subRepo.save(any())).thenAnswer(i -> i.getArgument(0));

        // invoke private recordSubscription via update path is heavy; call
        // create() which records the subscription for new members.
        memberController.create("org1", Map.of(
                "name", "Mem", "plan_id", "pl1", "plan_name", "Quarterly",
                "expiry_date", java.time.LocalDate.now().plusMonths(3).toString()));

        ArgumentCaptor<MemberSubscription> cap = ArgumentCaptor.forClass(MemberSubscription.class);
        verify(subRepo).save(cap.capture());
        MemberSubscription s = cap.getValue();
        assertEquals(0, s.getPrice().compareTo(new BigDecimal("2999")));       // paid price
        assertEquals(0, s.getOriginalPrice().compareTo(new BigDecimal("3999")));
        assertEquals(0, s.getDiscountAmount().compareTo(new BigDecimal("1000.00")));
        assertEquals("Sale", s.getOfferTitle());
    }
}
