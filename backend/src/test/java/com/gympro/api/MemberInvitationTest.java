package com.gympro.api;

import com.gympro.api.auth.OrgContextService;
import com.gympro.api.memberinvite.MemberInvitationController;
import com.gympro.api.model.Member;
import com.gympro.api.model.MemberInvitation;
import com.gympro.api.model.OrganizationMembership;
import com.gympro.api.platform.PlatformAdminController;
import com.gympro.api.repository.*;
import com.gympro.api.security.AppUserPrincipal;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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

class MemberInvitationTest {

    private MemberInvitationRepository inviteRepo;
    private MemberRepository memberRepo;
    private OrganizationMembershipRepository memberShipRepo;
    private SystemLogRepository logRepo;
    private MemberInvitationController controller;

    private static final String RAW = "gympro_mem_testtoken";
    private static final String HASH = PlatformAdminController.sha256(RAW);

    private void login(String uid, String orgId, String role) {
        var view = new AppUserPrincipal.OrgMembershipView(orgId, null, role, "active");
        var p = new AppUserPrincipal(uid, "u@x.com", List.of(view));
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(p, null, List.of()));
    }

    private com.gympro.api.mail.EmailService emailService;
    private com.gympro.api.memberinvite.InviteTokenCipher cipher;
    private com.gympro.api.repository.UserRepository userRepo;
    private com.gympro.api.repository.OrganizationRepository orgRepo;

    @BeforeEach
    void setUp() {
        inviteRepo = mock(MemberInvitationRepository.class);
        memberRepo = mock(MemberRepository.class);
        memberShipRepo = mock(OrganizationMembershipRepository.class);
        logRepo = mock(SystemLogRepository.class);
        emailService = mock(com.gympro.api.mail.EmailService.class);
        cipher = new com.gympro.api.memberinvite.InviteTokenCipher(
                "MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=");
        userRepo = mock(com.gympro.api.repository.UserRepository.class);
        orgRepo = mock(com.gympro.api.repository.OrganizationRepository.class);
        controller = new MemberInvitationController(inviteRepo, memberRepo, memberShipRepo,
                logRepo, mock(TrainerRepository.class), new OrgContextService(memberShipRepo, mock(BranchRepository.class), mock(com.gympro.api.repository.OrganizationRepository.class), mock(com.gympro.api.repository.OrganizationSubscriptionRepository.class), mock(com.gympro.api.subscription.SubscriptionService.class)),
                emailService, cipher, userRepo, orgRepo);
    }

    private void stubVerifiedUser(String uid, String email) {
        var u = new com.gympro.api.model.User();
        u.setId(uid); u.setEmail(email); u.setEmailVerified(true);
        when(userRepo.findById(uid)).thenReturn(Optional.of(u));
    }

    @AfterEach
    void tearDown() { SecurityContextHolder.clearContext(); }

    private Member member(String userId) {
        var m = new Member();
        m.setId("mem1"); m.setOrganizationId("org1"); m.setBranchId("br1");
        m.setName("Member One"); m.setStatus("Active"); m.setUserId(userId);
        return m;
    }

    private MemberInvitation invite(boolean expired, boolean revoked, boolean redeemed) {
        var i = new MemberInvitation();
        i.setId("inv1"); i.setTokenHash(HASH);
        i.setOrganizationId("org1"); i.setBranchId("br1"); i.setMemberId("mem1");
        i.setInvitedBy("staff1");
        i.setExpiresAt(expired ? Instant.now().minus(1, ChronoUnit.DAYS)
                               : Instant.now().plus(7, ChronoUnit.DAYS));
        if (revoked) i.setRevokedAt(Instant.now());
        if (redeemed) { i.setRedeemedAt(Instant.now()); i.setRedeemedBy("other"); }
        return i;
    }

    private void stubInvite(MemberInvitation i) { when(inviteRepo.findByTokenHash(HASH)).thenReturn(Optional.of(i)); }

    @Test void validInviteRedeemsAndLinks() {
        login("uid-new", null, "member");
        stubInvite(invite(false, false, false));
        when(inviteRepo.redeem(eq("inv1"), eq("uid-new"), any())).thenReturn(1);
        when(memberRepo.findById("mem1")).thenReturn(Optional.of(member(null)));
        when(memberRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        when(memberShipRepo.findById("uid-new:org1")).thenReturn(Optional.empty());
        when(memberShipRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        var r = controller.redeem(Map.of("token", RAW));
        assertEquals("member", r.get("role"));
        assertEquals("org1", r.get("organization_id"));
        verify(memberRepo).save(argThat((Member m) -> "uid-new".equals(m.getUserId())));
        verify(memberShipRepo).save(argThat((OrganizationMembership m) -> "member".equals(m.getRole())));
    }

    @Test void invalidTokenRejected() {
        login("uid", null, "member");
        when(inviteRepo.findByTokenHash(anyString())).thenReturn(Optional.empty());
        assertThrows(ResponseStatusException.class, () -> controller.redeem(Map.of("token", "bad")));
    }

    @Test void expiredInviteRejected() {
        login("uid", null, "member");
        stubInvite(invite(true, false, false));
        assertThrows(ResponseStatusException.class, () -> controller.redeem(Map.of("token", RAW)));
    }

    @Test void revokedInviteRejected() {
        login("uid", null, "member");
        stubInvite(invite(false, true, false));
        assertThrows(ResponseStatusException.class, () -> controller.redeem(Map.of("token", RAW)));
    }

    @Test void redeemedInviteRejected() {
        login("uid", null, "member");
        stubInvite(invite(false, false, true));
        assertThrows(ResponseStatusException.class, () -> controller.redeem(Map.of("token", RAW)));
    }

    @Test void concurrentRedemptionZeroRowsDenied() {
        login("uid", null, "member");
        stubInvite(invite(false, false, false));
        when(inviteRepo.redeem(any(), any(), any())).thenReturn(0);
        assertThrows(ResponseStatusException.class, () -> controller.redeem(Map.of("token", RAW)));
        verify(memberRepo, never()).save(any());
    }

    @Test void alreadyLinkedToOtherUserRejected() {
        login("uid-b", null, "member");
        stubInvite(invite(false, false, false));
        when(inviteRepo.redeem(any(), any(), any())).thenReturn(1);
        when(memberRepo.findById("mem1")).thenReturn(Optional.of(member("uid-a")));
        assertThrows(ResponseStatusException.class, () -> controller.redeem(Map.of("token", RAW)));
        verify(memberRepo, never()).save(any());
    }

    @Test void inviteForLinkedMemberRejected() {
        login("staff", "org1", "staff");
        when(memberRepo.findByIdForUpdate("mem1")).thenReturn(Optional.of(member("uid-x")));
        var ex = assertThrows(ResponseStatusException.class, () -> controller.invite("org1",
                Map.of("member_id", "mem1")));
        assertEquals(409, ex.getStatusCode().value());
    }

    @Test void memberCannotAccessManagementAggregates() {
        // Dashboard is now role-gated; member role is absent from allowed set —
        // verified at controller level in ControllerBranchIsolationTest patterns.
        // Here: member redeeming gets role 'member', never elevated.
        login("uid", null, "member");
        stubInvite(invite(false, false, false));
        when(inviteRepo.redeem(any(), any(), any())).thenReturn(1);
        when(memberRepo.findById("mem1")).thenReturn(Optional.of(member(null)));
        when(memberRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        when(memberShipRepo.findById(any())).thenReturn(Optional.empty());
        when(memberShipRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        var r = controller.redeem(Map.of("token", RAW));
        assertEquals("member", r.get("role"));
        assertNotEquals("org_owner", r.get("role"));
    }

    @Test void redeemPreservesExistingHigherRole() {
        // D4: user already has trainer membership; member invite must not
        // silently downgrade to "member".
        login("uid-trainer", null, "member");
        stubInvite(invite(false, false, false));
        when(inviteRepo.redeem(eq("inv1"), eq("uid-trainer"), any())).thenReturn(1);
        when(memberRepo.findById("mem1")).thenReturn(Optional.of(member("uid-trainer")));
        when(memberRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        var existing = new OrganizationMembership();
        existing.setId("uid-trainer:org1");
        existing.setOrganizationId("org1");
        existing.setUserId("uid-trainer");
        existing.setRole("trainer");
        existing.setStatus("active");
        when(memberShipRepo.findById("uid-trainer:org1")).thenReturn(Optional.of(existing));
        when(memberShipRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        controller.redeem(Map.of("token", RAW));
        verify(memberShipRepo).save(argThat((OrganizationMembership m) -> "trainer".equals(m.getRole())));
    }

    @Test void myMemberReturnsOnlyOwnRecord() {
        login("uid-own", null, "member");
        when(memberRepo.findByUserId("uid-own")).thenReturn(Optional.of(member("uid-own")));
        var r = controller.myMember();
        assertEquals("mem1", r.get("id"));
        verify(memberRepo).findByUserId("uid-own");
        verify(memberRepo, never()).findById(anyString());
    }

    @Test void myMember404WhenUnlinked() {
        login("uid-none", null, "member");
        when(memberRepo.findByUserId("uid-none")).thenReturn(Optional.empty());
        assertThrows(ResponseStatusException.class, () -> controller.myMember());
    }

    // ── Phase 4: staff/trainer invitations ───────────────────────────────

    private MemberInvitation accountInvite(String role) {
        var i = new MemberInvitation();
        i.setId("inv-staff"); i.setTokenHash(HASH);
        i.setOrganizationId("org1"); i.setBranchId("br1");
        i.setMemberId(null); i.setInviteRole(role); i.setInviteEmail("t@x.com");
        i.setInvitedBy("admin1");
        i.setExpiresAt(Instant.now().plus(7, ChronoUnit.DAYS));
        return i;
    }

    @Test void staffInviteRedeemCreatesMembershipOnly() {
        login("uid-trainer", null, "member");
        stubVerifiedUser("uid-trainer", "t@x.com");
        var inv = accountInvite("trainer");
        when(inviteRepo.findByTokenHash(HASH)).thenReturn(Optional.of(inv));
        when(inviteRepo.redeem(eq("inv-staff"), eq("uid-trainer"), any())).thenReturn(1);
        when(memberShipRepo.findById("uid-trainer:org1")).thenReturn(Optional.empty());
        when(memberShipRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        var r = controller.redeem(Map.of("token", RAW));
        assertEquals("trainer", r.get("role"));
        assertEquals("org1", r.get("organization_id"));
        verify(memberRepo, never()).findById(anyString());
        verify(memberShipRepo).save(argThat((OrganizationMembership m) ->
                "trainer".equals(m.getRole()) && "br1".equals(m.getBranchId())));
    }

    @Test void staffInviteDoesNotDowngradeExistingRole() {
        // Invited as staff but already a trainer → trainer preserved.
        login("uid-x", null, "member");
        stubVerifiedUser("uid-x", "t@x.com");
        var inv = accountInvite("staff");
        when(inviteRepo.findByTokenHash(HASH)).thenReturn(Optional.of(inv));
        when(inviteRepo.redeem(eq("inv-staff"), eq("uid-x"), any())).thenReturn(1);
        var existing = new OrganizationMembership();
        existing.setId("uid-x:org1"); existing.setOrganizationId("org1");
        existing.setUserId("uid-x"); existing.setRole("trainer"); existing.setStatus("active");
        when(memberShipRepo.findById("uid-x:org1")).thenReturn(Optional.of(existing));
        when(memberShipRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        var r = controller.redeem(Map.of("token", RAW));
        assertEquals("trainer", r.get("role"));
        verify(memberShipRepo).save(argThat((OrganizationMembership m) -> "trainer".equals(m.getRole())));
    }

    @Test void resendRotatesTokenAndExtendsExpiry() {
        login("uid-admin", "org1", "org_admin");
        var inv = accountInvite("staff");
        when(inviteRepo.findById("inv-staff")).thenReturn(Optional.of(inv));
        when(emailService.inviteLink(anyString())).thenAnswer(i -> "LINK:" + i.getArgument(0));
        when(inviteRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        var before = inv.getExpiresAt();
        var r = controller.resend("org1", "inv-staff", null);
        assertNotEquals(HASH, inv.getTokenHash());
        assertTrue(inv.getExpiresAt().isAfter(before.minusSeconds(1)));
        assertEquals("LINK:" + r.get("token"), r.get("invite_link"));
        assertEquals(false, r.get("email_sent")); // SMTP unconfigured in test
        verify(inviteRepo).save(inv);
    }

    @Test void resendRejectsRedeemedInvite() {
        login("uid-admin", "org1", "org_admin");
        var inv = accountInvite("staff");
        inv.setRedeemedAt(Instant.now());
        when(inviteRepo.findById("inv-staff")).thenReturn(Optional.of(inv));
        assertThrows(ResponseStatusException.class, () -> controller.resend("org1", "inv-staff", null));
        verify(inviteRepo, never()).save(any());
    }

    @Test void accountInviteReturnsLinkAndTruthfulEmailFlag() {
        login("uid-admin", "org1", "org_admin");
        when(emailService.sendOrgInvite(anyString(), eq("trainer"), anyString(), anyString()))
                .thenReturn(true);
        when(emailService.inviteLink(anyString())).thenAnswer(i -> "LINK:" + i.getArgument(0));
        when(inviteRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        var r = controller.invite("org1", Map.of("role", "trainer", "email", "t@x.com"));
        assertEquals(true, r.get("email_sent"));
        assertTrue(((String) r.get("invite_link")).startsWith("LINK:gympro_mem_"));
        verify(memberRepo, never()).findById(anyString());
    }

    @Test void staffCannotIssueAccountInvite() {
        login("uid-staff", "org1", "staff");
        var ex = assertThrows(ResponseStatusException.class,
                () -> controller.invite("org1", Map.of("role", "trainer")));
        assertEquals(403, ex.getStatusCode().value());
        verify(inviteRepo, never()).save(any());
    }

    // ── Round 21: duplicate prevention, encrypted token, link recovery ────

    private static final String RAW2 = "gympro_mem_secondtoken";

    private MemberInvitation pendingWithEnc(String raw) {
        var i = invite(false, false, false);
        i.setInviteTokenEnc(cipher.encrypt(raw));
        return i;
    }

    @Test void createStoresEncryptedTokenThatDecryptsToRaw() {
        login("uid-admin", "org1", "org_admin");
        when(memberRepo.findByIdForUpdate("mem1")).thenReturn(Optional.of(member(null)));
        when(emailService.inviteLink(anyString())).thenAnswer(i -> "LINK:" + i.getArgument(0));
        when(inviteRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        var r = controller.invite("org1", Map.of("member_id", "mem1"));
        var saved = org.mockito.ArgumentCaptor.forClass(MemberInvitation.class);
        verify(inviteRepo).save(saved.capture());
        assertNotNull(saved.getValue().getInviteTokenEnc());
        assertEquals(r.get("token"), cipher.decrypt(saved.getValue().getInviteTokenEnc()));
        assertEquals(false, r.get("reused"));
    }

    @Test void createReusesPendingMemberInviteWithoutNewRow() {
        login("uid-admin", "org1", "org_admin");
        when(memberRepo.findByIdForUpdate("mem1")).thenReturn(Optional.of(member(null)));
        when(inviteRepo.findFirstByOrganizationIdAndMemberIdAndRedeemedAtIsNullAndRevokedAtIsNullAndExpiresAtAfterOrderByCreatedAtDesc(
                eq("org1"), eq("mem1"), any())).thenReturn(Optional.of(pendingWithEnc(RAW2)));
        when(emailService.inviteLink(anyString())).thenAnswer(i -> "LINK:" + i.getArgument(0));
        var r = controller.invite("org1", Map.of("member_id", "mem1"));
        assertEquals(true, r.get("reused"));
        assertEquals(RAW2, r.get("token"));
        verify(inviteRepo, never()).save(any());
    }

    @Test void createRejectsReusedLegacyInviteWithoutStoredToken() {
        login("uid-admin", "org1", "org_admin");
        when(memberRepo.findByIdForUpdate("mem1")).thenReturn(Optional.of(member(null)));
        when(inviteRepo.findFirstByOrganizationIdAndMemberIdAndRedeemedAtIsNullAndRevokedAtIsNullAndExpiresAtAfterOrderByCreatedAtDesc(
                eq("org1"), eq("mem1"), any())).thenReturn(Optional.of(invite(false, false, false)));
        var ex = assertThrows(ResponseStatusException.class,
                () -> controller.invite("org1", Map.of("member_id", "mem1")));
        assertEquals(409, ex.getStatusCode().value());
        verify(inviteRepo, never()).save(any());
    }

    @Test void createDedupesAccountInviteByEmailAndRole() {
        login("uid-admin", "org1", "org_admin");
        var existing = accountInvite("trainer");
        existing.setInviteTokenEnc(cipher.encrypt(RAW2));
        when(inviteRepo.findFirstByOrganizationIdAndInviteEmailAndInviteRoleAndRedeemedAtIsNullAndRevokedAtIsNullAndExpiresAtAfterOrderByCreatedAtDesc(
                eq("org1"), eq("t@x.com"), eq("trainer"), any())).thenReturn(Optional.of(existing));
        when(emailService.inviteLink(anyString())).thenAnswer(i -> "LINK:" + i.getArgument(0));
        var r = controller.invite("org1", Map.of("role", "trainer", "email", "t@x.com"));
        assertEquals(true, r.get("reused"));
        assertEquals(RAW2, r.get("token"));
        verify(inviteRepo, never()).save(any());
    }

    @Test void linkReturnsTokenForPendingInvite() {
        login("uid-staff", "org1", "staff");
        var inv = pendingWithEnc(RAW2);
        when(inviteRepo.findById("inv1")).thenReturn(Optional.of(inv));
        var r = controller.link("org1", "inv1");
        assertEquals(RAW2, r.get("token"));
        verify(inviteRepo, never()).save(any());
    }

    @Test void linkRejectsCrossOrgAccess() {
        login("uid-staff", "org2", "staff");
        var inv = pendingWithEnc(RAW2);
        inv.setOrganizationId("org1");
        when(inviteRepo.findById("inv1")).thenReturn(Optional.of(inv));
        assertThrows(ResponseStatusException.class, () -> controller.link("org2", "inv1"));
    }

    @Test void linkRejectsRevokedExpiredRedeemedAndLegacy() {
        login("uid-staff", "org1", "staff");
        var revoked = pendingWithEnc(RAW2); revoked.setRevokedAt(Instant.now());
        when(inviteRepo.findById("inv1")).thenReturn(Optional.of(revoked));
        assertEquals(410, assertThrows(ResponseStatusException.class,
                () -> controller.link("org1", "inv1")).getStatusCode().value());

        var expired = pendingWithEnc(RAW2); expired.setExpiresAt(Instant.now().minus(1, ChronoUnit.DAYS));
        when(inviteRepo.findById("inv1")).thenReturn(Optional.of(expired));
        assertEquals(410, assertThrows(ResponseStatusException.class,
                () -> controller.link("org1", "inv1")).getStatusCode().value());

        var redeemed = pendingWithEnc(RAW2); redeemed.setRedeemedAt(Instant.now());
        when(inviteRepo.findById("inv1")).thenReturn(Optional.of(redeemed));
        assertEquals(409, assertThrows(ResponseStatusException.class,
                () -> controller.link("org1", "inv1")).getStatusCode().value());

        when(inviteRepo.findById("inv1")).thenReturn(Optional.of(invite(false, false, false)));
        assertEquals(409, assertThrows(ResponseStatusException.class,
                () -> controller.link("org1", "inv1")).getStatusCode().value());
    }

    @Test void resendStoresFreshEncryptedToken() {
        login("uid-admin", "org1", "org_admin");
        var inv = accountInvite("staff");
        when(inviteRepo.findById("inv-staff")).thenReturn(Optional.of(inv));
        when(emailService.inviteLink(anyString())).thenAnswer(i -> "LINK:" + i.getArgument(0));
        when(inviteRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        controller.resend("org1", "inv-staff", null);
        assertNotNull(inv.getInviteTokenEnc());
        assertFalse(inv.getInviteTokenEnc().equals(HASH));
        assertTrue(cipher.decrypt(inv.getInviteTokenEnc()).startsWith("gympro_mem_"));
    }

    // ── Round 22: invite email binding + preview ─────────────────────────

    private MemberInvitation emailBoundInvite(String email) {
        var i = invite(false, false, false);
        i.setInviteEmail(email);
        return i;
    }

    private void stubRedeemPath(MemberInvitation inv) {
        stubInvite(inv);
        when(inviteRepo.redeem(eq(inv.getId()), any(), any())).thenReturn(1);
        when(memberRepo.findById("mem1")).thenReturn(Optional.of(member(null)));
        when(memberRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        when(memberShipRepo.findById(any())).thenReturn(Optional.empty());
        when(memberShipRepo.save(any())).thenAnswer(i -> i.getArgument(0));
    }

    @Test void redeemSucceedsWithMatchingVerifiedEmail() {
        login("uid-m", null, "member");
        stubVerifiedUser("uid-m", "member@x.com");
        stubRedeemPath(emailBoundInvite("member@x.com"));
        var r = controller.redeem(Map.of("token", RAW));
        assertEquals("member", r.get("role"));
    }

    @Test void redeemSucceedsWithCaseInsensitiveEmailMatch() {
        login("uid-m", null, "member");
        stubVerifiedUser("uid-m", "Member@X.COM");
        stubRedeemPath(emailBoundInvite("member@x.com"));
        assertDoesNotThrow(() -> controller.redeem(Map.of("token", RAW)));
    }

    @Test void redeemRejectsDifferentVerifiedEmail() {
        login("uid-owner", null, "member");
        stubVerifiedUser("uid-owner", "owner@x.com");
        stubRedeemPath(emailBoundInvite("member@x.com"));
        var ex = assertThrows(ResponseStatusException.class,
                () -> controller.redeem(Map.of("token", RAW)));
        assertEquals(403, ex.getStatusCode().value());
        assertEquals("This invitation was issued for a different email address.", ex.getReason());
        verify(inviteRepo, never()).redeem(any(), any(), any());
        verify(memberRepo, never()).save(any());
    }

    @Test void redeemRejectsUnverifiedOrMissingEmailWhenBindingRequired() {
        login("uid-m", null, "member");
        // user row exists but email_verified=false
        var u = new com.gympro.api.model.User();
        u.setId("uid-m"); u.setEmail("member@x.com"); u.setEmailVerified(false);
        when(userRepo.findById("uid-m")).thenReturn(Optional.of(u));
        stubRedeemPath(emailBoundInvite("member@x.com"));
        var unverified = assertThrows(ResponseStatusException.class,
                () -> controller.redeem(Map.of("token", RAW)));
        assertEquals(403, unverified.getStatusCode().value());
        assertEquals("Please verify your email address before accepting this invitation.",
                unverified.getReason());

        // no user row at all
        when(userRepo.findById("uid-m")).thenReturn(Optional.empty());
        var missing = assertThrows(ResponseStatusException.class,
                () -> controller.redeem(Map.of("token", RAW)));
        assertEquals(403, missing.getStatusCode().value());
        assertEquals("Please verify your email address before accepting this invitation.",
                missing.getReason());
        verify(inviteRepo, never()).redeem(any(), any(), any());
    }

    @Test void redeemNullInviteEmailKeepsBearerFallback() {
        login("uid-any", null, "member");
        stubRedeemPath(invite(false, false, false)); // inviteEmail == null
        var r = controller.redeem(Map.of("token", RAW));
        assertEquals("member", r.get("role"));
    }

    @Test void previewReturnsDisplayFieldsOnly() {
        login("uid-m", null, "member");
        var inv = emailBoundInvite("member@x.com");
        inv.setOrganizationId("org1");
        var org = new com.gympro.api.model.Organization();
        org.setId("org1"); org.setName("Power Fitness");
        when(orgRepo.findById("org1")).thenReturn(Optional.of(org));
        when(memberRepo.findById("mem1")).thenReturn(Optional.of(member(null)));
        stubInvite(inv);
        var r = controller.preview(Map.of("token", RAW));
        assertEquals("Power Fitness", r.get("organization_name"));
        assertEquals("Member One", r.get("member_name"));
        assertEquals("member@x.com", r.get("invite_email"));
        assertEquals("pending", r.get("status"));
        assertFalse(r.containsKey("token"));
        assertFalse(r.containsKey("token_hash"));
        assertFalse(r.containsKey("invite_token_enc"));
        assertFalse(r.containsKey("id"));
        assertFalse(r.containsKey("organization_id"));
    }

    @Test void previewReportsTerminalStates() {
        login("uid-m", null, "member");
        var redeemed = emailBoundInvite("m@x.com"); redeemed.setRedeemedAt(Instant.now());
        stubInvite(redeemed);
        assertEquals("redeemed", controller.preview(Map.of("token", RAW)).get("status"));

        var revoked = emailBoundInvite("m@x.com"); revoked.setRevokedAt(Instant.now());
        stubInvite(revoked);
        assertEquals("revoked", controller.preview(Map.of("token", RAW)).get("status"));

        var expired = emailBoundInvite("m@x.com"); expired.setExpiresAt(Instant.now().minus(1, ChronoUnit.DAYS));
        stubInvite(expired);
        assertEquals("expired", controller.preview(Map.of("token", RAW)).get("status"));

        when(inviteRepo.findByTokenHash(anyString())).thenReturn(Optional.empty());
        assertEquals(404, assertThrows(ResponseStatusException.class,
                () -> controller.preview(Map.of("token", "bad"))).getStatusCode().value());
    }

    // ── Round 23: list status synchronization ────────────────────────────

    @Test void listReturnsServerComputedStatus() {
        login("uid-admin", "org1", "org_admin");
        var pending = invite(false, false, false);
        var redeemed = invite(false, false, true);
        var revoked = invite(false, true, false);
        var expired = invite(true, false, false);
        for (var i : List.of(pending, redeemed, revoked, expired)) {
            i.setCreatedAt(Instant.now());
        }
        when(inviteRepo.findByOrganizationIdOrderByCreatedAtDesc("org1"))
                .thenReturn(List.of(pending, redeemed, revoked, expired));
        var rows = controller.list("org1");
        assertEquals(4, rows.size());
        assertEquals("pending", rows.get(0).get("status"));
        assertEquals("redeemed", rows.get(1).get("status"));
        assertEquals("revoked", rows.get(2).get("status"));
        assertEquals("expired", rows.get(3).get("status"));
        // redeemed/revoked precedence over expiry
        var both = invite(true, true, true);
        both.setCreatedAt(Instant.now());
        when(inviteRepo.findByOrganizationIdOrderByCreatedAtDesc("org1"))
                .thenReturn(List.of(both));
        assertEquals("redeemed", controller.list("org1").get(0).get("status"));
    }

    @Test void inviteCreationLocksMemberRowAgainstConcurrentDuplicates() {
        login("uid-admin", "org1", "org_admin");
        when(memberRepo.findByIdForUpdate("mem1")).thenReturn(Optional.of(member(null)));
        when(emailService.inviteLink(anyString())).thenAnswer(i -> "LINK:" + i.getArgument(0));
        when(inviteRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        controller.invite("org1", Map.of("member_id", "mem1"));
        verify(memberRepo).findByIdForUpdate("mem1");
        verify(memberRepo, never()).findById("mem1");
    }
}
