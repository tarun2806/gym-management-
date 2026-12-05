package com.gympro.api;

import com.gympro.api.auth.OrgContextService;
import com.gympro.api.model.OrganizationMembership;
import com.gympro.api.org.OrgController;
import com.gympro.api.repository.*;
import com.gympro.api.security.AppUserPrincipal;
import com.gympro.api.subscription.SubscriptionService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Phase 4 Decision A.4 — self-service org leave + last-owner protection. */
class OrgLeaveTest {

    private OrganizationMembershipRepository membershipRepo;
    private OrgController controller;

    private void login(String uid) {
        var p = new AppUserPrincipal(uid, "u@x.com", List.of());
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(p, null, List.of()));
    }

    private OrganizationMembership membership(String userId, String role) {
        var m = new OrganizationMembership();
        m.setId(userId + ":org1");
        m.setOrganizationId("org1");
        m.setUserId(userId);
        m.setRole(role);
        m.setStatus("active");
        return m;
    }

    @BeforeEach
    void setUp() {
        membershipRepo = mock(OrganizationMembershipRepository.class);
        controller = new OrgController(mock(OrganizationRepository.class),
                mock(BranchRepository.class), membershipRepo, mock(UserRepository.class),
                new OrgContextService(membershipRepo, mock(BranchRepository.class),
                        mock(OrganizationRepository.class),
                        mock(OrganizationSubscriptionRepository.class), mock(SubscriptionService.class)),
                mock(com.gympro.api.plans.MembershipPlanSeedService.class));
    }

    @AfterEach
    void tearDown() { SecurityContextHolder.clearContext(); }

    @Test
    void soleOwnerCannotLeave() {
        login("owner1");
        var sole = membership("owner1", "org_owner");
        when(membershipRepo.findByOrganizationId("org1")).thenReturn(List.of(sole));
        var ex = assertThrows(ResponseStatusException.class, () -> controller.leaveOrganization("org1"));
        assertEquals(409, ex.getStatusCode().value());
        verify(membershipRepo, never()).save(any());
    }

    @Test
    void ownerCanLeaveWhenAnotherOwnerExists() {
        login("owner1");
        var mine = membership("owner1", "org_owner");
        var other = membership("owner2", "org_owner");
        when(membershipRepo.findByOrganizationId("org1")).thenReturn(List.of(mine, other));
        when(membershipRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        var r = controller.leaveOrganization("org1");
        assertEquals(true, r.get("left"));
        assertEquals("left", mine.getStatus());
        assertEquals("active", other.getStatus()); // untouched
    }

    @Test
    void memberCanLeaveFreely() {
        login("u2");
        var m = membership("u2", "member");
        when(membershipRepo.findByOrganizationId("org1")).thenReturn(List.of(m));
        when(membershipRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        var r = controller.leaveOrganization("org1");
        assertEquals(true, r.get("left"));
        assertEquals("left", m.getStatus());
    }

    @Test
    void leaveWithoutMembership404() {
        login("ghost");
        when(membershipRepo.findByOrganizationId("org1")).thenReturn(List.of());
        var ex = assertThrows(ResponseStatusException.class, () -> controller.leaveOrganization("org1"));
        assertEquals(404, ex.getStatusCode().value());
    }
}
