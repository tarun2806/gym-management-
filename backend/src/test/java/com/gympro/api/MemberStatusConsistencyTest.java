package com.gympro.api;

import com.gympro.api.auth.OrgContextService;
import com.gympro.api.mail.EmailService;
import com.gympro.api.members.MemberController;
import com.gympro.api.members.MemberLifecycleService;
import com.gympro.api.model.Member;
import com.gympro.api.model.OrganizationMembership;
import com.gympro.api.repository.*;
import com.gympro.api.security.AppUserPrincipal;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * members.account_status is the single source of truth for account state.
 * Legacy members.status writes must flow through the lifecycle guards, and
 * read endpoints must never filter on the legacy column.
 */
class MemberStatusConsistencyTest {

    private MemberRepository memberRepo;
    private MemberSubscriptionRepository subRepo;
    private MembershipPlanRepository planRepo;
    private PaymentRepository paymentRepo;
    private MemberLifecycleService lifecycle;
    private MemberController controller;

    @BeforeEach
    void setUp() {
        memberRepo = mock(MemberRepository.class);
        subRepo = mock(MemberSubscriptionRepository.class);
        planRepo = mock(MembershipPlanRepository.class);
        paymentRepo = mock(PaymentRepository.class);
        var orgContext = new OrgContextService(mock(OrganizationMembershipRepository.class),
                mock(BranchRepository.class), mock(OrganizationRepository.class),
                mock(OrganizationSubscriptionRepository.class),
                mock(com.gympro.api.subscription.SubscriptionService.class));
        lifecycle = new MemberLifecycleService(memberRepo, subRepo, planRepo, paymentRepo);
        controller = new MemberController(memberRepo, mock(MemberInvitationRepository.class),
                orgContext, mock(EmailService.class), subRepo, planRepo,
                mock(TrainerRepository.class), lifecycle);
        lenient().when(memberRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        lenient().when(subRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        lenient().when(paymentRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        lenient().when(subRepo.findByMemberIdOrderByCreatedAtDesc(anyString())).thenReturn(List.of());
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

    private void stubMember(Member m) { when(memberRepo.findById(m.getId())).thenReturn(Optional.of(m)); }

    @Test void legacyStatusEditSuspendsThroughLifecycle() {
        login("owner1", "org1", "org_owner");
        Member m = member("org1"); stubMember(m);

        controller.update("org1", "m1", Map.of("status", "Suspended"));

        assertEquals("SUSPENDED", m.getAccountStatus());
        assertEquals("Suspended", m.getStatus());
        assertNotNull(m.getSuspendedAt());
        assertEquals("owner1", m.getSuspendedBy());
    }

    @Test void legacyStatusEditReactivatesOnlyWithValidMembership() {
        login("owner1", "org1", "org_owner");
        Member m = member("org1");
        m.setAccountStatus("SUSPENDED"); m.setStatus("Suspended");
        m.setExpiryDate(LocalDate.now().plusDays(10));
        stubMember(m);

        controller.update("org1", "m1", Map.of("status", "Active"));
        assertEquals("ACTIVE", m.getAccountStatus());
        assertNull(m.getSuspensionReason());
    }

    @Test void reactivationWithoutValidMembershipIsRejected() {
        login("owner1", "org1", "org_owner");
        Member m = member("org1");
        m.setAccountStatus("SUSPENDED"); m.setStatus("Suspended");
        m.setExpiryDate(LocalDate.now().minusDays(1)); // expired
        stubMember(m);

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> controller.update("org1", "m1", Map.of("status", "Active")));
        assertEquals(409, ex.getStatusCode().value());
        assertEquals("SUSPENDED", m.getAccountStatus()); // unchanged
    }

    @Test void pendingAndInactiveMapToAccountStatus() {
        login("owner1", "org1", "org_owner");
        Member m = member("org1"); stubMember(m);

        controller.update("org1", "m1", Map.of("status", "Pending"));
        assertEquals("PENDING", m.getAccountStatus());

        controller.update("org1", "m1", Map.of("status", "Inactive"));
        assertEquals("INACTIVE", m.getAccountStatus());
    }

    @Test void unknownLegacyLabelLeavesAccountStatusUntouched() {
        login("owner1", "org1", "org_owner");
        Member m = member("org1"); stubMember(m);

        controller.update("org1", "m1", Map.of("status", "VIP-Member"));
        assertEquals("ACTIVE", m.getAccountStatus());
        assertEquals("VIP-Member", m.getStatus()); // historical label preserved
    }

    @Test void activeEndpointFiltersOnAccountStatusNotLegacyStatus() {
        login("owner1", "org1", "org_owner");
        when(memberRepo.findByOrganizationIdAndAccountStatus("org1", "ACTIVE"))
                .thenReturn(List.of(member("org1")));

        List<Member> out = controller.active("org1");

        assertEquals(1, out.size());
        verify(memberRepo).findByOrganizationIdAndAccountStatus("org1", "ACTIVE");
        verify(memberRepo, never()).findByOrganizationIdAndStatus(anyString(), anyString());
    }

    @Test void createMapsLegacyStatusOntoAccountStatus() {
        login("owner1", "org1", "org_owner");
        when(memberRepo.save(any())).thenAnswer(i -> i.getArgument(0));

        Member saved = controller.create("org1", Map.of(
                "name", "New Person", "status", "Pending"));

        assertEquals("PENDING", saved.getAccountStatus());
        assertEquals("Pending", saved.getStatus());
    }
}
