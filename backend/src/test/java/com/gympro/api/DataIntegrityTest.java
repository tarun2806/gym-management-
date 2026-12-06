package com.gympro.api;

import com.gympro.api.admin.AdminController;
import com.gympro.api.auth.OrgContextService;
import com.gympro.api.members.MemberController;
import com.gympro.api.mail.EmailService;
import com.gympro.api.model.Branch;
import com.gympro.api.model.Member;
import com.gympro.api.model.OrganizationMembership;
import com.gympro.api.model.User;
import com.gympro.api.org.OrgController;
import com.gympro.api.repository.*;
import com.gympro.api.security.AppUserPrincipal;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Phase 7 — FK-referenced deletes must return 409, not 500. */
class DataIntegrityTest {

    private MemberRepository memberRepo;
    private MemberInvitationRepository inviteRepo;
    private MemberSubscriptionRepository memberSubRepo;
    private MembershipPlanRepository planRepo;
    private BranchRepository branchRepo;
    private OrganizationRepository orgRepo;
    private OrganizationMembershipRepository membershipRepo;
    private UserRepository userRepo;
    private SystemLogRepository logRepo;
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
        inviteRepo = mock(MemberInvitationRepository.class);
        memberSubRepo = mock(MemberSubscriptionRepository.class);
        planRepo = mock(MembershipPlanRepository.class);
        branchRepo = mock(BranchRepository.class);
        orgRepo = mock(OrganizationRepository.class);
        membershipRepo = mock(OrganizationMembershipRepository.class);
        userRepo = mock(UserRepository.class);
        logRepo = mock(SystemLogRepository.class);
        orgContext = new OrgContextService(
                mock(OrganizationMembershipRepository.class), branchRepo, orgRepo,
                mock(OrganizationSubscriptionRepository.class),
                mock(com.gympro.api.subscription.SubscriptionService.class));
    }

    @AfterEach
    void tearDown() { SecurityContextHolder.clearContext(); }

    private MemberController memberController() {
        return new MemberController(memberRepo, inviteRepo, orgContext,
                mock(EmailService.class), memberSubRepo, planRepo,
                mock(TrainerRepository.class), mock(com.gympro.api.members.MemberLifecycleService.class));
    }

    private OrgController orgController() {
        return new OrgController(orgRepo, branchRepo, membershipRepo, userRepo, orgContext,
                mock(com.gympro.api.plans.MembershipPlanSeedService.class));
    }

    @Test
    void memberDeleteWithHistoryReturns409() {
        login("org1", "org_admin");
        Member m = new Member();
        m.setId("mem1");
        m.setOrganizationId("org1");
        when(memberRepo.findById("mem1")).thenReturn(Optional.of(m));
        doThrow(new DataIntegrityViolationException("fk"))
                .when(memberRepo).delete(any(Member.class));
        var ex = assertThrows(ResponseStatusException.class,
                () -> memberController().delete("org1", "mem1"));
        assertEquals(409, ex.getStatusCode().value());
    }

    @Test
    void memberDeleteCleanReturns204() {
        login("org1", "org_admin");
        Member m = new Member();
        m.setId("mem1");
        m.setOrganizationId("org1");
        when(memberRepo.findById("mem1")).thenReturn(Optional.of(m));
        assertEquals(204, memberController().delete("org1", "mem1").getStatusCode().value());
        verify(memberRepo).delete(m);
    }

    @Test
    void branchDeleteWithDependentsReturns409() {
        login("org1", "org_admin");
        Branch b = new Branch();
        b.setId("br1");
        b.setOrganizationId("org1");
        when(branchRepo.findById("br1")).thenReturn(Optional.of(b));
        doThrow(new DataIntegrityViolationException("fk"))
                .when(branchRepo).delete(any(Branch.class));
        var ex = assertThrows(ResponseStatusException.class,
                () -> orgController().deleteBranch("org1", "br1"));
        assertEquals(409, ex.getStatusCode().value());
    }

    @Test
    void orgDeleteWithBusinessRecordsReturns409() {
        login("org1", "org_owner");
        var org = new com.gympro.api.model.Organization();
        org.setId("org1");
        when(orgRepo.findById("org1")).thenReturn(Optional.of(org));
        when(membershipRepo.findByOrganizationId("org1")).thenReturn(List.of());
        when(branchRepo.findByOrganizationId("org1")).thenReturn(List.of());
        doThrow(new DataIntegrityViolationException("fk"))
                .when(orgRepo).deleteById("org1");
        var ex = assertThrows(ResponseStatusException.class,
                () -> orgController().deleteOrganization("org1"));
        assertEquals(409, ex.getStatusCode().value());
    }

    @Test
    void membershipAddRaceReturns409() {
        login("org1", "org_owner");
        User u = new User();
        u.setId("u-new");
        when(userRepo.findById("u-new")).thenReturn(Optional.of(u));
        when(membershipRepo.existsById("u-new:org1")).thenReturn(false);
        when(membershipRepo.save(any())).thenThrow(new DataIntegrityViolationException("dup"));
        var controller = new AdminController(userRepo, membershipRepo, logRepo, orgRepo, orgContext);
        var ex = assertThrows(ResponseStatusException.class,
                () -> controller.addMember("org1",
                        Map.<String, Object>of("user_id", "u-new", "role", "staff")));
        assertEquals(409, ex.getStatusCode().value());
    }
}
