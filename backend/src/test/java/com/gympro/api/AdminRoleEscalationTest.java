package com.gympro.api;

import com.gympro.api.admin.AdminController;
import com.gympro.api.auth.OrgContextService;
import com.gympro.api.model.OrganizationMembership;
import com.gympro.api.repository.*;
import com.gympro.api.security.AppUserPrincipal;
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

class AdminRoleEscalationTest {

    private OrganizationMembershipRepository membershipRepo;
    private SystemLogRepository logRepo;
    private UserRepository userRepo;
    private BranchRepository branchRepo;
    private AdminController controller;

    private void login(String orgId, String role) {
        var view = new AppUserPrincipal.OrgMembershipView(orgId, null, role, "active");
        var p = new AppUserPrincipal("uid-" + role, "a@b.c", List.of(view));
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(p, null, List.of()));
    }

    @BeforeEach
    void setUp() {
        membershipRepo = mock(OrganizationMembershipRepository.class);
        logRepo = mock(SystemLogRepository.class);
        userRepo = mock(UserRepository.class);
        branchRepo = mock(BranchRepository.class);
        controller = new AdminController(userRepo, membershipRepo,
                logRepo, mock(com.gympro.api.repository.OrganizationRepository.class),
                new OrgContextService(mock(OrganizationMembershipRepository.class), branchRepo, mock(com.gympro.api.repository.OrganizationRepository.class), mock(com.gympro.api.repository.OrganizationSubscriptionRepository.class), mock(com.gympro.api.subscription.SubscriptionService.class)));
    }

    @AfterEach
    void tearDown() { SecurityContextHolder.clearContext(); }

    private OrganizationMembership target() {
        var m = new OrganizationMembership();
        m.setId("u1:org1");
        m.setOrganizationId("org1");
        m.setUserId("u1");
        m.setRole("staff");
        m.setStatus("active");
        return m;
    }

    @Test
    void orgAdminCannotAssignPlatformAdmin() {
        login("org1", "org_admin");
        when(membershipRepo.findById("u1:org1")).thenReturn(Optional.of(target()));
        assertThrows(ResponseStatusException.class, () -> controller.setRole("org1", "u1:org1",
                Map.of("role", "platform_admin")));
        verify(membershipRepo, never()).save(any());
    }

    @Test
    void orgAdminCannotAssignOrgOwner() {
        login("org1", "org_admin");
        when(membershipRepo.findById("u1:org1")).thenReturn(Optional.of(target()));
        assertThrows(ResponseStatusException.class, () -> controller.setRole("org1", "u1:org1",
                Map.of("role", "org_owner")));
        verify(membershipRepo, never()).save(any());
    }

    @Test
    void unknownRoleRejected() {
        login("org1", "org_owner");
        when(membershipRepo.findById("u1:org1")).thenReturn(Optional.of(target()));
        var ex = assertThrows(ResponseStatusException.class, () -> controller.setRole("org1", "u1:org1",
                Map.of("role", "superuser")));
        assertEquals(400, ex.getStatusCode().value());
        verify(membershipRepo, never()).save(any());
    }

    @Test
    void orgAdminCannotDemoteOrgOwner() {
        // D3: target currently org_owner; caller org_admin must be rejected
        // even when assigning a low-privilege role.
        login("org1", "org_admin");
        var ownerTarget = target();
        ownerTarget.setRole("org_owner");
        when(membershipRepo.findById("u1:org1")).thenReturn(Optional.of(ownerTarget));
        var ex = assertThrows(ResponseStatusException.class, () -> controller.setRole("org1", "u1:org1",
                Map.of("role", "member")));
        assertEquals(403, ex.getStatusCode().value());
        verify(membershipRepo, never()).save(any());
    }

    @Test
    void orgAdminCannotDemoteOrgAdmin() {
        login("org1", "org_admin");
        var adminTarget = target();
        adminTarget.setRole("org_admin");
        when(membershipRepo.findById("u1:org1")).thenReturn(Optional.of(adminTarget));
        var ex = assertThrows(ResponseStatusException.class, () -> controller.setRole("org1", "u1:org1",
                Map.of("role", "staff")));
        assertEquals(403, ex.getStatusCode().value());
        verify(membershipRepo, never()).save(any());
    }

    @Test
    void orgOwnerCanAssignStaffAndAuditLogged() {
        login("org1", "org_owner");
        when(membershipRepo.findById("u1:org1")).thenReturn(Optional.of(target()));
        when(membershipRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        var saved = controller.setRole("org1", "u1:org1", Map.of("role", "trainer"));
        assertEquals("trainer", saved.getRole());
        verify(logRepo).save(argThat(l -> "membership.role_changed".equals(l.getAction())));
    }

    @Test
    void orgAdminCannotAddMemberWithOwnerRole() {
        login("org1", "org_admin");
        when(membershipRepo.findById("u1:org1")).thenReturn(Optional.of(target()));
        assertThrows(ResponseStatusException.class, () -> controller.addMember("org1",
                Map.of("user_id", "u2", "role", "org_owner")));
        verify(membershipRepo, never()).save(any());
    }

    // ── Phase 3 regressions ──────────────────────────────────────────────

    @Test
    void orgAdminCannotOverwriteExistingOwnerMembershipViaAddMember() {
        // P3-1: addMember must not merge over an existing uid:org membership —
        // that would bypass the role-change protections entirely.
        login("org1", "org_admin");
        when(userRepo.findById("owner1")).thenReturn(Optional.of(new com.gympro.api.model.User()));
        when(membershipRepo.existsById("owner1:org1")).thenReturn(true);
        var ex = assertThrows(ResponseStatusException.class, () -> controller.addMember("org1",
                Map.of("user_id", "owner1", "role", "member")));
        assertEquals(409, ex.getStatusCode().value());
        verify(membershipRepo, never()).save(any());
    }

    @Test
    void addMemberRejectsForeignBranchId() {
        // P3-1b: client-supplied branch_id must belong to the org.
        login("org1", "org_admin");
        when(userRepo.findById("u2")).thenReturn(Optional.of(new com.gympro.api.model.User()));
        when(membershipRepo.existsById("u2:org1")).thenReturn(false);
        var b = new com.gympro.api.model.Branch();
        b.setId("branchA");
        when(branchRepo.findByOrganizationId("org1")).thenReturn(List.of(b));
        var ex = assertThrows(ResponseStatusException.class, () -> controller.addMember("org1",
                Map.of("user_id", "u2", "role", "staff", "branch_id", "branchFromOrg2")));
        assertEquals(400, ex.getStatusCode().value());
        verify(membershipRepo, never()).save(any());
    }

    @Test
    void orgAdminCannotSuspendOwnerMembership() {
        // P3-2: setStatus must protect elevated current roles like setRole does.
        login("org1", "org_admin");
        var ownerM = target();
        ownerM.setRole("org_owner");
        when(membershipRepo.findById("u1:org1")).thenReturn(Optional.of(ownerM));
        var ex = assertThrows(ResponseStatusException.class, () -> controller.setStatus("org1", "u1:org1",
                Map.of("status", "suspended")));
        assertEquals(403, ex.getStatusCode().value());
        verify(membershipRepo, never()).save(any());
    }

    @Test
    void orgAdminCannotDeleteOwnerUser() {
        // P3-3: deleteUser removes the global User row — must not be usable
        // by an org_admin against the org owner.
        login("org1", "org_admin");
        var ownerM = target();
        ownerM.setUserId("owner1");
        ownerM.setRole("org_owner");
        when(membershipRepo.findByOrganizationId("org1")).thenReturn(List.of(ownerM));
        var ex = assertThrows(ResponseStatusException.class,
                () -> controller.deleteUser("org1", "owner1"));
        assertEquals(403, ex.getStatusCode().value());
        verify(userRepo, never()).deleteById(anyString());
    }

    @Test
    void orgAdminCannotSuspendOwnerUserAccount() {
        login("org1", "org_admin");
        var ownerM = target();
        ownerM.setUserId("owner1");
        ownerM.setRole("org_owner");
        when(membershipRepo.findByOrganizationId("org1")).thenReturn(List.of(ownerM));
        var ex = assertThrows(ResponseStatusException.class, () -> controller.setUserStatus("org1", "owner1",
                Map.of("status", "suspended")));
        assertEquals(403, ex.getStatusCode().value());
        verify(userRepo, never()).save(any());
    }

    @Test
    void logsAreScopedToRequestedOrg() {
        // P3-4: /admin/logs must not leak other tenants' audit entries.
        login("org1", "org_admin");
        when(logRepo.findTop50ByOrgIdOrderByCreatedAtDesc("org1")).thenReturn(List.of());
        controller.logs("org1");
        verify(logRepo).findTop50ByOrgIdOrderByCreatedAtDesc("org1");
        verify(logRepo, never()).findTop50ByOrderByCreatedAtDesc();
    }

    // ── Phase 4: last-owner protection (Decision A) ─────────────────────

    private OrganizationMembership ownerMembership(String userId) {
        var m = target();
        m.setUserId(userId);
        m.setRole("org_owner");
        m.setStatus("active");
        return m;
    }

    @Test
    void soleOwnerCannotBeDemoted() {
        login("org1", "org_owner");
        var sole = ownerMembership("u1");
        when(membershipRepo.findById("u1:org1")).thenReturn(Optional.of(sole));
        when(membershipRepo.findByOrganizationId("org1")).thenReturn(List.of(sole));
        var ex = assertThrows(ResponseStatusException.class, () -> controller.setRole("org1", "u1:org1",
                Map.of("role", "org_admin")));
        assertEquals(409, ex.getStatusCode().value());
        verify(membershipRepo, never()).save(any());
    }

    @Test
    void soleOwnerCannotBeSuspended() {
        login("org1", "org_owner");
        var sole = ownerMembership("u1");
        when(membershipRepo.findById("u1:org1")).thenReturn(Optional.of(sole));
        when(membershipRepo.findByOrganizationId("org1")).thenReturn(List.of(sole));
        var ex = assertThrows(ResponseStatusException.class, () -> controller.setStatus("org1", "u1:org1",
                Map.of("status", "suspended")));
        assertEquals(409, ex.getStatusCode().value());
        verify(membershipRepo, never()).save(any());
    }

    @Test
    void ownerCanBeDemotedWhenAnotherOwnerExists() {
        login("org1", "org_owner");
        var targetOwner = ownerMembership("u1");
        var otherOwner = ownerMembership("u2");
        when(membershipRepo.findById("u1:org1")).thenReturn(Optional.of(targetOwner));
        when(membershipRepo.findByOrganizationId("org1")).thenReturn(List.of(targetOwner, otherOwner));
        when(membershipRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        var saved = controller.setRole("org1", "u1:org1", Map.of("role", "org_admin"));
        assertEquals("org_admin", saved.getRole());
    }

    @Test
    void deactivateUserBlocksSoleOwner() {
        // Decision B + A: org-removal of the last owner is refused.
        login("org1", "org_owner");
        var sole = ownerMembership("owner1");
        when(membershipRepo.findByOrganizationId("org1")).thenReturn(List.of(sole));
        var ex = assertThrows(ResponseStatusException.class,
                () -> controller.deactivateUser("org1", "owner1"));
        assertEquals(409, ex.getStatusCode().value());
        verify(membershipRepo, never()).save(any());
    }

    @Test
    void deactivateUserRemovesOnlyOrgMembership() {
        // Decision B: deactivates this org's membership; User row and other
        // orgs are never touched (verify userRepo never called).
        login("org1", "org_owner");
        var m = target();
        m.setUserId("u2");
        m.setRole("staff");
        m.setStatus("active");
        when(membershipRepo.findByOrganizationId("org1")).thenReturn(List.of(m));
        when(membershipRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        var r = controller.deactivateUser("org1", "u2");
        assertEquals(1, r.get("deactivated"));
        assertEquals("deactivated", m.getStatus());
        verify(userRepo, never()).deleteById(anyString());
        verify(userRepo, never()).save(any());
    }

    @Test
    void ownershipTransferPromotesTargetAndStepsDownCaller() {
        login("org1", "org_owner"); // caller uid = "uid-org_owner"
        var callerM = ownerMembership("uid-org_owner");
        var targetM = target();
        targetM.setUserId("u2");
        targetM.setRole("staff");
        targetM.setStatus("active");
        when(membershipRepo.findByOrganizationId("org1")).thenReturn(List.of(callerM, targetM));
        when(membershipRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        var r = controller.transferOwnership("org1", Map.of("user_id", "u2"));
        assertEquals("u2", r.get("new_owner"));
        assertEquals("org_owner", targetM.getRole());
        assertEquals("org_admin", callerM.getRole());
        verify(logRepo).save(argThat(l -> "membership.ownership_transferred".equals(l.getAction())));
    }

    @Test
    void nonOwnerCannotTransferOwnership() {
        login("org1", "org_admin");
        var ex = assertThrows(ResponseStatusException.class,
                () -> controller.transferOwnership("org1", Map.of("user_id", "u2")));
        assertEquals(403, ex.getStatusCode().value());
        verify(membershipRepo, never()).save(any());
    }
}
