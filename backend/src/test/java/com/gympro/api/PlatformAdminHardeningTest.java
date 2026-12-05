package com.gympro.api;

import com.gympro.api.admin.AdminController;
import com.gympro.api.auth.OrgContextService;
import com.gympro.api.model.Organization;
import com.gympro.api.model.OrganizationMembership;
import com.gympro.api.model.SystemLog;
import com.gympro.api.model.User;
import com.gympro.api.platform.PlatformAdminController;
import com.gympro.api.repository.*;
import com.gympro.api.security.AppUserPrincipal;
import com.gympro.api.subscription.SubscriptionService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * Platform Admin hardening: privileged-read audit logging, client audit-log
 * spoofing resistance, and the platform_admin-vs-org-role separation.
 */
class PlatformAdminHardeningTest {

    private OwnerActivationKeyRepository keyRepo;
    private UserRepository userRepo;
    private SystemLogRepository logRepo;
    private OrganizationRepository orgRepo;
    private OrganizationMembershipRepository membershipRepo;
    private BranchRepository branchRepo;
    private OrganizationSubscriptionRepository subscriptionRepo;
    private SubscriptionPlanRepository planRepo;
    private SubscriptionPaymentRepository paymentRepo;
    private SubscriptionEventRepository eventRepo;
    private SubscriptionService subscriptionService;
    private PlatformAdminController platformController;
    private AdminController adminController;

    private OrgContextService orgContext() {
        return new OrgContextService(mock(OrganizationMembershipRepository.class),
                branchRepo, orgRepo, subscriptionRepo, subscriptionService);
    }

    /** Login with an explicit membership list (empty = no org membership). */
    private void login(String uid, String email, boolean platformAdmin,
                       AppUserPrincipal.OrgMembershipView... memberships) {
        var p = new AppUserPrincipal(uid, email, List.of(memberships));
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(p, null, List.of()));
        User u = new User();
        u.setId(uid);
        u.setEmail(email);
        u.setPlatformAdmin(platformAdmin);
        when(userRepo.findById(uid)).thenReturn(Optional.of(u));
    }

    private static AppUserPrincipal.OrgMembershipView member(String orgId, String role) {
        return new AppUserPrincipal.OrgMembershipView(orgId, null, role, "active");
    }

    @BeforeEach
    void setUp() {
        keyRepo = mock(OwnerActivationKeyRepository.class);
        userRepo = mock(UserRepository.class);
        logRepo = mock(SystemLogRepository.class);
        orgRepo = mock(OrganizationRepository.class);
        membershipRepo = mock(OrganizationMembershipRepository.class);
        branchRepo = mock(BranchRepository.class);
        subscriptionRepo = mock(OrganizationSubscriptionRepository.class);
        planRepo = mock(SubscriptionPlanRepository.class);
        paymentRepo = mock(SubscriptionPaymentRepository.class);
        eventRepo = mock(SubscriptionEventRepository.class);
        subscriptionService = mock(SubscriptionService.class);
        OrgContextService ctx = orgContext();
        platformController = new PlatformAdminController(keyRepo, userRepo, logRepo, ctx,
                orgRepo, membershipRepo, branchRepo, subscriptionRepo, planRepo,
                paymentRepo, eventRepo, subscriptionService);
        adminController = new AdminController(userRepo, membershipRepo, logRepo,
                orgRepo, ctx);
        when(logRepo.save(any())).thenAnswer(i -> i.getArgument(0));
    }

    @AfterEach
    void tearDown() { SecurityContextHolder.clearContext(); }

    // ── Role separation ──────────────────────────────────────────────────

    @Test
    void platformAdminWithoutMembershipGetsNoOrgAccess() {
        // Platform flag alone must never satisfy org membership checks.
        login("admin-uid", "admin@x.com", true);
        var ex = assertThrows(ResponseStatusException.class,
                () -> adminController.memberships("org1"));
        assertEquals(403, ex.getStatusCode().value());
    }

    @Test
    void platformAdminWithRealOwnerMembershipGetsOwnerAccess() {
        login("admin-uid", "admin@x.com", true, member("org1", "org_owner"));
        when(membershipRepo.findByOrganizationId("org1")).thenReturn(List.of());
        assertDoesNotThrow(() -> adminController.memberships("org1"));
    }

    @Test
    void orgOwnerWithoutPlatformFlagDeniedPlatformReads() {
        login("owner-uid", "owner@x.com", false, member("org1", "org_owner"));
        var ex = assertThrows(ResponseStatusException.class, platformController::metrics);
        assertEquals(403, ex.getStatusCode().value());
        // The denied attempt itself is audited with a failure outcome.
        ArgumentCaptor<SystemLog> cap = ArgumentCaptor.forClass(SystemLog.class);
        verify(logRepo).save(cap.capture());
        SystemLog denied = cap.getValue();
        assertEquals("platform.metrics_viewed", denied.getAction());
        assertEquals("owner-uid", denied.getUserId());
        assertEquals("warning", denied.getLevel());
        assertTrue(denied.getMessage().contains("outcome=failure"));
        assertNotNull(denied.getCreatedAt());
    }

    @Test
    void crossOrganizationAccessDenied() {
        login("u1", "u@x.com", false, member("org1", "org_owner"));
        var ex = assertThrows(ResponseStatusException.class,
                () -> adminController.memberships("org2"));
        assertEquals(403, ex.getStatusCode().value());
    }

    // ── Privileged-read audit logging ────────────────────────────────────

    @Test
    void organizationDetailsReadIsAudited() {
        login("admin-uid", "admin@x.com", true);
        Organization o = new Organization();
        o.setId("org1");
        o.setName("Acme");
        o.setSlug("acme");
        o.setStatus("active");
        when(orgRepo.findById("org1")).thenReturn(Optional.of(o));
        when(membershipRepo.findByOrganizationId("org1")).thenReturn(List.of());
        when(branchRepo.findByOrganizationId("org1")).thenReturn(List.of());
        when(paymentRepo.findByOrganizationIdOrderByCreatedAtDesc("org1")).thenReturn(List.of());
        when(eventRepo.findByOrganizationIdOrderByCreatedAtDesc("org1")).thenReturn(List.of());

        var detail = platformController.organizationDetails("org1");
        assertEquals("org1", detail.get("id"));

        ArgumentCaptor<SystemLog> cap = ArgumentCaptor.forClass(SystemLog.class);
        verify(logRepo).save(cap.capture());
        SystemLog audit = cap.getValue();
        assertEquals("platform.organization_viewed", audit.getAction());
        assertEquals("admin-uid", audit.getUserId());
        assertEquals("organization", audit.getTargetType());
        assertEquals("org1", audit.getTargetId());
        assertEquals("info", audit.getLevel());
        assertTrue(audit.getMessage().contains("outcome=success"));
        assertNotNull(audit.getCreatedAt());
        // No secrets or tenant payloads in the audit record.
        assertFalse(audit.getMessage().contains("Acme"));
    }

    @Test
    void metricsAndListReadsAreAudited() {
        login("admin-uid", "admin@x.com", true);
        when(keyRepo.findAllByOrderByCreatedAtDesc()).thenReturn(List.of());
        when(planRepo.findAllByOrderByCreatedAtDesc()).thenReturn(List.of());
        when(orgRepo.count()).thenReturn(0L);
        when(orgRepo.findAll()).thenReturn(List.of());
        when(subscriptionRepo.findAll()).thenReturn(List.of());
        when(paymentRepo.findAll()).thenReturn(List.of());
        when(membershipRepo.findAll()).thenReturn(List.of());

        platformController.listKeys();
        platformController.listPlans();
        platformController.metrics();

        ArgumentCaptor<SystemLog> cap = ArgumentCaptor.forClass(SystemLog.class);
        verify(logRepo, times(3)).save(cap.capture());
        List<SystemLog> saved = cap.getAllValues();
        assertTrue(saved.stream().anyMatch(l -> "platform.activation_keys_listed".equals(l.getAction())));
        assertTrue(saved.stream().anyMatch(l -> "platform.subscription_plans_listed".equals(l.getAction())));
        assertTrue(saved.stream().anyMatch(l -> "platform.metrics_viewed".equals(l.getAction())));
        for (SystemLog l : saved) {
            assertEquals("admin-uid", l.getUserId());
            assertTrue(l.getMessage().contains("outcome=success"));
            assertNotNull(l.getCreatedAt());
        }
    }

    @Test
    void auditFailureDoesNotBreakReadEndpoint() {
        login("admin-uid", "admin@x.com", true);
        when(keyRepo.findAllByOrderByCreatedAtDesc()).thenReturn(List.of());
        doThrow(new RuntimeException("db down")).when(logRepo).save(any());
        assertDoesNotThrow(() -> platformController.listKeys());
    }

    // ── Client audit-log hardening (POST /api/admin/logs) ─────────────────

    @Test
    void clientCannotForgePrivilegedAuditActions() {
        login("staff-uid", "staff@x.com", false, member("org1", "org_admin"));
        for (String forged : List.of(
                "platform.org_suspended", "platform.metrics_viewed",
                "membership.role_changed", "membership.ownership_transferred",
                "member.invite_revoked", "owner.registration_completed",
                "platform_org_suspended", "membership_role_changed")) {
            var ex = assertThrows(ResponseStatusException.class,
                    () -> adminController.addLog("org1", Map.of("action", forged, "message", "fake")));
            assertEquals(400, ex.getStatusCode().value(), "action should be rejected: " + forged);
        }
        verify(logRepo, never()).save(any());
    }

    @Test
    void clientAuditLogCannotImpersonateAnotherActor() {
        login("staff-uid", "staff@x.com", false, member("org1", "org_admin"));
        var saved = adminController.addLog("org1", Map.of(
                "action", "org_delete",
                "level", "warning",
                "message", "Organization deleted: ID org9",
                "user_name", "org_owner",
                "user_id", "victim-uid"));
        // Actor identity is server-derived — body fields are never trusted.
        assertEquals("staff-uid", saved.getUserId());
        assertEquals("staff@x.com", saved.getUserName());
        assertEquals("org1", saved.getOrgId());
        assertEquals("org_delete", saved.getAction());
        assertEquals("warning", saved.getLevel());
        assertNotNull(saved.getCreatedAt());
    }

    @Test
    void legitimateClientAuditEventsStillAccepted() {
        login("staff-uid", "staff@x.com", false, member("org1", "staff"));
        var saved = adminController.addLog("org1", Map.of(
                "action", "workout_delete",
                "level", "warning",
                "message", "Workout plan deleted: ID w1"));
        assertEquals("workout_delete", saved.getAction());
        assertEquals("staff-uid", saved.getUserId());
    }

    @Test
    void clientAuditLogRejectsInvalidInput() {
        login("staff-uid", "staff@x.com", false, member("org1", "staff"));
        assertThrows(ResponseStatusException.class,
                () -> adminController.addLog("org1", Map.of("action", "", "message", "x")));
        assertThrows(ResponseStatusException.class,
                () -> adminController.addLog("org1", Map.of("action", "has space", "message", "x")));
        assertThrows(ResponseStatusException.class,
                () -> adminController.addLog("org1", Map.of("action", "ok_action", "level", "critical", "message", "x")));
        assertThrows(ResponseStatusException.class,
                () -> adminController.addLog("org1", Map.of("action", "ok_action", "message", " ")));
        verify(logRepo, never()).save(any());
    }
}
