package com.gympro.api;

import com.gympro.api.auth.OrgContextService;
import com.gympro.api.memberinvite.InviteTokenCipher;
import com.gympro.api.memberinvite.MemberInvitationController;
import com.gympro.api.model.MemberInvitation;
import com.gympro.api.model.Trainer;
import com.gympro.api.platform.PlatformAdminController;
import com.gympro.api.repository.*;
import com.gympro.api.security.AppUserPrincipal;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

/**
 * Trainer-card invitation lifecycle: trainer_id association, org isolation,
 * dedupe, token rotation on resend, revoke, and no bearer-token exposure for
 * redeemed/expired/revoked rows.
 */
class TrainerInvitationTest {

    private MemberInvitationRepository inviteRepo;
    private MemberRepository memberRepo;
    private OrganizationMembershipRepository memberShipRepo;
    private SystemLogRepository logRepo;
    private TrainerRepository trainerRepo;
    private com.gympro.api.mail.EmailService emailService;
    private InviteTokenCipher cipher;
    private UserRepository userRepo;
    private OrganizationRepository orgRepo;
    private MemberInvitationController controller;

    @BeforeEach
    void setUp() {
        inviteRepo = mock(MemberInvitationRepository.class);
        memberRepo = mock(MemberRepository.class);
        memberShipRepo = mock(OrganizationMembershipRepository.class);
        logRepo = mock(SystemLogRepository.class);
        trainerRepo = mock(TrainerRepository.class);
        emailService = mock(com.gympro.api.mail.EmailService.class);
        cipher = new InviteTokenCipher("MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=");
        userRepo = mock(UserRepository.class);
        orgRepo = mock(OrganizationRepository.class);
        controller = new MemberInvitationController(inviteRepo, memberRepo, memberShipRepo,
                logRepo, trainerRepo,
                new OrgContextService(memberShipRepo, mock(BranchRepository.class), orgRepo,
                        mock(OrganizationSubscriptionRepository.class),
                        mock(com.gympro.api.subscription.SubscriptionService.class)),
                emailService, cipher, userRepo, orgRepo);
    }

    @AfterEach
    void tearDown() { SecurityContextHolder.clearContext(); }

    private void login(String uid, String orgId, String role) {
        var view = new AppUserPrincipal.OrgMembershipView(orgId, null, role, "active");
        var p = new AppUserPrincipal(uid, "u@x.com", List.of(view));
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(p, null, List.of()));
    }

    private Trainer trainer(String orgId) {
        var t = new Trainer();
        t.setId("tr1"); t.setOrganizationId(orgId); t.setBranchId("br1");
        t.setName("Coach One"); t.setEmail("coach@x.com"); t.setStatus("Active");
        return t;
    }

    private MemberInvitation trainerInvite(String status) {
        var i = new MemberInvitation();
        i.setId("inv-t1");
        i.setTokenHash(PlatformAdminController.sha256("gympro_mem_tok"));
        i.setOrganizationId("org1"); i.setBranchId("br1");
        i.setTrainerId("tr1"); i.setInviteRole("trainer"); i.setInviteEmail("coach@x.com");
        i.setInvitedBy("owner1");
        i.setInviteTokenEnc(cipher.encrypt("gympro_mem_tok"));
        i.setExpiresAt(Instant.now().plus(7, ChronoUnit.DAYS));
        switch (status) {
            case "redeemed" -> { i.setRedeemedAt(Instant.now()); i.setRedeemedBy("uid-t"); }
            case "revoked" -> i.setRevokedAt(Instant.now());
            case "expired" -> i.setExpiresAt(Instant.now().minus(1, ChronoUnit.DAYS));
            default -> { }
        }
        return i;
    }

    private void stubPendingLookup(Optional<MemberInvitation> pending) {
        when(inviteRepo.findFirstByOrganizationIdAndTrainerIdAndRedeemedAtIsNullAndRevokedAtIsNullAndExpiresAtAfterOrderByCreatedAtDesc(
                eq("org1"), eq("tr1"), any())).thenReturn(pending);
    }

    @Test void trainerInviteAssociatesTrainerEmailAndOrg() {
        login("owner1", "org1", "org_owner");
        when(trainerRepo.findById("tr1")).thenReturn(Optional.of(trainer("org1")));
        stubPendingLookup(Optional.empty());
        when(inviteRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        when(emailService.inviteLink(anyString())).thenReturn("https://app/#/login?mode=member&token=x");

        var res = controller.invite("org1", Map.of("role", "trainer", "trainer_id", "tr1"));

        assertEquals(false, res.get("reused"));
        assertNotNull(res.get("token"));
        ArgumentCaptor<MemberInvitation> cap = ArgumentCaptor.forClass(MemberInvitation.class);
        verify(inviteRepo).save(cap.capture());
        MemberInvitation saved = cap.getValue();
        assertEquals("tr1", saved.getTrainerId());
        assertEquals("trainer", saved.getInviteRole());
        assertEquals("coach@x.com", saved.getInviteEmail());
        assertEquals("org1", saved.getOrganizationId());
        assertEquals("br1", saved.getBranchId());
        assertNull(saved.getMemberId());
        verify(emailService).sendOrgInvite(eq("coach@x.com"), eq("trainer"), anyString(), anyString());
    }

    @Test void trainerInviteRejectsCrossOrgTrainer() {
        login("owner1", "org1", "org_owner");
        when(trainerRepo.findById("tr1")).thenReturn(Optional.of(trainer("org2")));
        var ex = assertThrows(ResponseStatusException.class,
                () -> controller.invite("org1", Map.of("role", "trainer", "trainer_id", "tr1")));
        assertEquals(404, ex.getStatusCode().value());
        verify(inviteRepo, never()).save(any());
    }

    @Test void trainerInviteRejectsMismatchedRole() {
        login("owner1", "org1", "org_owner");
        var ex = assertThrows(ResponseStatusException.class,
                () -> controller.invite("org1", Map.of("role", "member", "trainer_id", "tr1")));
        assertEquals(400, ex.getStatusCode().value());
    }

    @Test void staffCannotIssueTrainerInvite() {
        login("staff1", "org1", "staff");
        when(trainerRepo.findById("tr1")).thenReturn(Optional.of(trainer("org1")));
        var ex = assertThrows(ResponseStatusException.class,
                () -> controller.invite("org1", Map.of("role", "trainer", "trainer_id", "tr1")));
        assertEquals(403, ex.getStatusCode().value());
    }

    @Test void pendingTrainerInviteIsReusedNotDuplicated() {
        login("owner1", "org1", "org_owner");
        when(trainerRepo.findById("tr1")).thenReturn(Optional.of(trainer("org1")));
        stubPendingLookup(Optional.of(trainerInvite("pending")));

        var res = controller.invite("org1", Map.of("role", "trainer", "trainer_id", "tr1"));

        assertEquals(true, res.get("reused"));
        assertEquals("inv-t1", res.get("id"));
        verify(inviteRepo, never()).save(any());
    }

    @Test void listGroupsTrainerInviteAndNeverExposesToken() {
        login("owner1", "org1", "org_owner");
        when(inviteRepo.findByOrganizationIdOrderByCreatedAtDesc("org1"))
                .thenReturn(List.of(trainerInvite("pending")));

        var rows = controller.list("org1", "current");

        assertEquals(1, rows.size());
        var row = rows.get(0);
        assertEquals("tr1", row.get("trainer_id"));
        assertEquals("trainer", row.get("invite_role"));
        assertEquals("pending", row.get("status"));
        assertEquals(true, row.get("link_available"));
        assertFalse(row.containsKey("token"));
        assertFalse(row.containsKey("token_hash"));
        assertFalse(row.containsKey("invite_token_enc"));
    }

    @Test void listReportsExpiredAndRevokedStatuses() {
        login("owner1", "org1", "org_owner");
        // Same trainer → one grouped row; the newest attempt is current and the
        // older one stays reachable via history. Distinct created_at makes the
        // revoked invite current.
        var expired = trainerInvite("expired"); expired.setId("inv-e");
        expired.setCreatedAt(Instant.now().minus(2, ChronoUnit.DAYS));
        var revoked = trainerInvite("revoked"); revoked.setId("inv-r");
        revoked.setCreatedAt(Instant.now().minus(1, ChronoUnit.DAYS));
        when(inviteRepo.findByOrganizationIdOrderByCreatedAtDesc("org1"))
                .thenReturn(List.of(revoked, expired));

        var rows = controller.list("org1", "current");
        assertEquals(1, rows.size());
        assertEquals("revoked", rows.get(0).get("status"));
        @SuppressWarnings("unchecked")
        var history = (List<Map<String, Object>>) rows.get(0).get("history");
        assertEquals(1, history.size());
        assertEquals("expired", history.get(0).get("status"));
    }

    @Test void redeemedInviteLinkIsDenied() {
        login("owner1", "org1", "org_owner");
        when(inviteRepo.findById("inv-t1")).thenReturn(Optional.of(trainerInvite("redeemed")));
        var ex = assertThrows(ResponseStatusException.class,
                () -> controller.link("org1", "inv-t1"));
        assertEquals(409, ex.getStatusCode().value());
    }

    @Test void crossOrgInviteLinkIsDenied() {
        login("owner1", "org1", "org_owner");
        var foreign = trainerInvite("pending");
        foreign.setOrganizationId("org2");
        when(inviteRepo.findById("inv-t1")).thenReturn(Optional.of(foreign));
        var ex = assertThrows(ResponseStatusException.class,
                () -> controller.link("org1", "inv-t1"));
        assertEquals(404, ex.getStatusCode().value());
    }

    @Test void pendingLinkReturnsDecryptableToken() {
        login("owner1", "org1", "org_owner");
        when(inviteRepo.findById("inv-t1")).thenReturn(Optional.of(trainerInvite("pending")));
        var res = controller.link("org1", "inv-t1");
        assertEquals("gympro_mem_tok", res.get("token"));
    }

    @Test void resendRotatesTokenAndExtendsExpiry() {
        login("owner1", "org1", "org_owner");
        var inv = trainerInvite("pending");
        Instant oldExpiry = inv.getExpiresAt();
        inv.setExpiresAt(Instant.now().plus(1, ChronoUnit.DAYS)); // near expiry
        when(inviteRepo.findById("inv-t1")).thenReturn(Optional.of(inv));
        when(inviteRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        when(memberRepo.findById(isNull())).thenReturn(Optional.empty());
        when(emailService.inviteLink(anyString())).thenReturn("https://app/#/x");

        var res = controller.resend("org1", "inv-t1", Map.of());

        assertNotNull(res.get("token"));
        assertTrue(inv.getExpiresAt().isAfter(oldExpiry.minus(6, ChronoUnit.DAYS)));
        verify(inviteRepo).save(inv);
        verify(logRepo).save(argThat(l -> "member.invite_resent".equals(l.getAction())));
    }

    @Test void revokeBlocksFurtherRedemption() {
        login("owner1", "org1", "org_owner");
        var inv = trainerInvite("pending");
        when(inviteRepo.findById("inv-t1")).thenReturn(Optional.of(inv));
        when(inviteRepo.save(any())).thenAnswer(i -> i.getArgument(0));

        controller.revoke("org1", "inv-t1");

        assertNotNull(inv.getRevokedAt());
        // redeem path rejects revoked rows before any mutation
        login("uid-t", null, "member");
        when(inviteRepo.findByTokenHash(anyString())).thenReturn(Optional.of(inv));
        var ex = assertThrows(ResponseStatusException.class,
                () -> controller.redeem(Map.of("token", "gympro_mem_tok")));
        assertEquals(410, ex.getStatusCode().value());
        verify(inviteRepo, never()).redeem(any(), any(), any());
    }

    @Test void memberInviteFlowUnaffectedByTrainerColumn() {
        // A member invite (no trainer_id) still dedupes on member_id and saves null trainer.
        login("staff1", "org1", "staff");
        var m = new com.gympro.api.model.Member();
        m.setId("mem1"); m.setOrganizationId("org1"); m.setBranchId("br1");
        m.setName("Mem"); m.setStatus("Active"); m.setUserId(null);
        when(memberRepo.findByIdForUpdate("mem1")).thenReturn(Optional.of(m));
        when(inviteRepo.findFirstByOrganizationIdAndMemberIdAndRedeemedAtIsNullAndRevokedAtIsNullAndExpiresAtAfterOrderByCreatedAtDesc(
                eq("org1"), eq("mem1"), any())).thenReturn(Optional.empty());
        when(inviteRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        when(emailService.inviteLink(anyString())).thenReturn("https://app/#/x");

        var res = controller.invite("org1", Map.of("member_id", "mem1"));
        assertEquals(false, res.get("reused"));
        ArgumentCaptor<MemberInvitation> cap = ArgumentCaptor.forClass(MemberInvitation.class);
        verify(inviteRepo).save(cap.capture());
        assertNull(cap.getValue().getTrainerId());
        assertEquals("mem1", cap.getValue().getMemberId());
    }

    // ── Redemption: trainer profile linkage ────────────────────────────────

    private static final String INVITE_TOKEN = "gympro_mem_tok";

    private void stubRedeemAccount(String uid, String email) {
        var u = new com.gympro.api.model.User();
        u.setId(uid); u.setEmail(email); u.setEmailVerified(true);
        when(userRepo.findById(uid)).thenReturn(Optional.of(u));
        when(inviteRepo.findByTokenHash(PlatformAdminController.sha256(INVITE_TOKEN)))
                .thenReturn(Optional.of(trainerInvite("pending")));
        when(inviteRepo.redeem(eq("inv-t1"), eq(uid), any())).thenReturn(1);
        when(memberShipRepo.findById(uid + ":org1")).thenReturn(Optional.empty());
        when(memberShipRepo.save(any())).thenAnswer(i -> i.getArgument(0));
    }

    @Test void redeemTrainerInviteLinksTrainerProfileToUser() {
        login("uid-t", null, "member");
        stubRedeemAccount("uid-t", "coach@x.com");
        var t = trainer("org1");
        when(trainerRepo.findById("tr1")).thenReturn(Optional.of(t));

        var res = controller.redeem(Map.of("token", INVITE_TOKEN));

        assertEquals("trainer", res.get("role"));
        assertEquals("org1", res.get("organization_id"));
        assertEquals("uid-t", t.getUserId());
        verify(trainerRepo).save(t);
        verify(memberShipRepo).save(argThat(om ->
                "trainer".equals(om.getRole()) && "active".equals(om.getStatus())));
    }

    @Test void redeemTrainerInviteLinksByEmailWhenTrainerIdAbsent() {
        login("uid-t", null, "member");
        stubRedeemAccount("uid-t", "coach@x.com");
        var inv = trainerInvite("pending");
        inv.setTrainerId(null);
        when(inviteRepo.findByTokenHash(PlatformAdminController.sha256(INVITE_TOKEN)))
                .thenReturn(Optional.of(inv));
        var t = trainer("org1");
        when(trainerRepo.findByOrganizationId("org1")).thenReturn(List.of(t));

        var res = controller.redeem(Map.of("token", INVITE_TOKEN));

        assertEquals("trainer", res.get("role"));
        assertEquals("uid-t", t.getUserId());
        verify(trainerRepo).save(t);
    }

    @Test void redeemTrainerInviteRejectsProfileOwnedByAnotherAccount() {
        login("uid-t", null, "member");
        stubRedeemAccount("uid-t", "coach@x.com");
        var t = trainer("org1");
        t.setUserId("uid-other");
        when(trainerRepo.findById("tr1")).thenReturn(Optional.of(t));

        var ex = assertThrows(ResponseStatusException.class,
                () -> controller.redeem(Map.of("token", INVITE_TOKEN)));
        assertEquals(409, ex.getStatusCode().value());
        verify(trainerRepo, never()).save(any());
    }

    @Test void redeemTrainerInviteWithoutMatchingProfileStillGrantsRole() {
        login("uid-t", null, "member");
        stubRedeemAccount("uid-t", "coach@x.com");
        when(trainerRepo.findById("tr1")).thenReturn(Optional.empty());
        when(trainerRepo.findByOrganizationId("org1")).thenReturn(List.of());

        var res = controller.redeem(Map.of("token", INVITE_TOKEN));

        assertEquals("trainer", res.get("role"));
        verify(trainerRepo, never()).save(any());
    }

    @Test void memberInviteRedeemNeverTouchesTrainerProfiles() {
        login("uid-m", null, "member");
        var u = new com.gympro.api.model.User();
        u.setId("uid-m"); u.setEmail("mem@x.com"); u.setEmailVerified(true);
        when(userRepo.findById("uid-m")).thenReturn(Optional.of(u));
        var inv = new MemberInvitation();
        inv.setId("inv-m1"); inv.setTokenHash(PlatformAdminController.sha256(INVITE_TOKEN));
        inv.setOrganizationId("org1"); inv.setMemberId("mem1"); inv.setInviteRole("member");
        inv.setInviteEmail("mem@x.com"); inv.setInvitedBy("owner1");
        inv.setExpiresAt(Instant.now().plus(7, ChronoUnit.DAYS));
        when(inviteRepo.findByTokenHash(PlatformAdminController.sha256(INVITE_TOKEN)))
                .thenReturn(Optional.of(inv));
        when(inviteRepo.redeem(eq("inv-m1"), eq("uid-m"), any())).thenReturn(1);
        var m = new com.gympro.api.model.Member();
        m.setId("mem1"); m.setOrganizationId("org1"); m.setUserId(null);
        when(memberRepo.findById("mem1")).thenReturn(Optional.of(m));
        when(memberShipRepo.findById("uid-m:org1")).thenReturn(Optional.empty());
        when(memberShipRepo.save(any())).thenAnswer(i -> i.getArgument(0));

        var res = controller.redeem(Map.of("token", INVITE_TOKEN));

        assertEquals("member", res.get("role"));
        verify(trainerRepo, never()).findById(anyString());
        verify(trainerRepo, never()).save(any());
    }
}
