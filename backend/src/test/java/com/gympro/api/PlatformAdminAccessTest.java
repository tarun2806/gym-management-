package com.gympro.api;

import com.gympro.api.auth.OrgContextService;
import com.gympro.api.model.OwnerActivationKey;
import com.gympro.api.model.User;
import com.gympro.api.onboarding.ActivationRequestAdminService;
import com.gympro.api.onboarding.PlatformActivationRequestController;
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
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Vendor (/api/platform) authorization + activation-key lifecycle unit tests. */
class PlatformAdminAccessTest {

    private OwnerActivationKeyRepository keyRepo;
    private UserRepository userRepo;
    private SystemLogRepository logRepo;
    private PlatformAdminController controller;
    private PlatformActivationRequestController activationRequests;

    private OrgContextService orgContext() {
        return new OrgContextService(mock(OrganizationMembershipRepository.class),
                mock(BranchRepository.class), mock(OrganizationRepository.class),
                mock(OrganizationSubscriptionRepository.class), mock(SubscriptionService.class));
    }

    private void login(String uid, boolean platformAdmin) {
        var p = new AppUserPrincipal(uid, "u@x.com", List.of());
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(p, null, List.of()));
        User u = new User();
        u.setId(uid);
        u.setPlatformAdmin(platformAdmin);
        when(userRepo.findById(uid)).thenReturn(Optional.of(u));
    }

    @BeforeEach
    void setUp() {
        keyRepo = mock(OwnerActivationKeyRepository.class);
        userRepo = mock(UserRepository.class);
        logRepo = mock(SystemLogRepository.class);
        OrgContextService ctx = orgContext();
        controller = new PlatformAdminController(keyRepo, userRepo, logRepo, ctx,
                mock(OrganizationRepository.class), mock(OrganizationMembershipRepository.class),
                mock(BranchRepository.class), mock(OrganizationSubscriptionRepository.class),
                mock(SubscriptionPlanRepository.class), mock(SubscriptionPaymentRepository.class),
                mock(SubscriptionEventRepository.class), mock(SubscriptionService.class));
        activationRequests = new PlatformActivationRequestController(
                mock(ActivationRequestAdminService.class), ctx, userRepo);
    }

    @AfterEach
    void tearDown() { SecurityContextHolder.clearContext(); }

    @Test
    void orgOwnerDeniedVendorAccess() {
        // Authenticated gym owner (platform_admin=false) must get 403 on every
        // vendor endpoint — org membership never implies platform authority.
        login("owner-uid", false);
        for (var call : List.<Runnable>of(
                () -> controller.listKeys(),
                () -> controller.createKey(null),
                () -> controller.revoke("k1"),
                () -> controller.listOrganizations(),
                () -> controller.metrics())) {
            var ex = assertThrows(ResponseStatusException.class, call::run);
            assertEquals(403, ex.getStatusCode().value());
        }
        verify(keyRepo, never()).save(any());
    }

    @Test
    void unauthenticatedDenied() {
        var ex = assertThrows(ResponseStatusException.class, controller::listKeys);
        assertEquals(401, ex.getStatusCode().value());
    }

    @Test
    void activationRequestsRequirePlatformAdmin() {
        // Non-admin authenticated user → 403 on every activation-request endpoint.
        login("owner-uid", false);
        for (var call : List.<Runnable>of(
                () -> activationRequests.list(null, null, 0, 20),
                () -> activationRequests.stats(),
                () -> activationRequests.detail("r1"),
                () -> activationRequests.update("r1", Map.of()),
                () -> activationRequests.markContacted("r1"),
                () -> activationRequests.issueKey("r1"),
                () -> activationRequests.markKeySent("r1"))) {
            var ex = assertThrows(ResponseStatusException.class, call::run);
            assertEquals(403, ex.getStatusCode().value());
        }
    }

    @Test
    void activationRequestsUnauthenticatedDenied() {
        var ex = assertThrows(ResponseStatusException.class,
                () -> activationRequests.list(null, null, 0, 20));
        assertEquals(401, ex.getStatusCode().value());
    }

    @Test
    void platformAdminCanListAndCreateKeys() {
        login("admin-uid", true);
        when(keyRepo.findAllByOrderByCreatedAtDesc()).thenReturn(List.of());
        assertTrue(controller.listKeys().isEmpty());

        when(keyRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        Map<String, Object> res = controller.createKey(Map.of("label", "Acme"));
        String raw = (String) res.get("key");
        assertTrue(raw.startsWith("gympro_own_"));

        ArgumentCaptor<OwnerActivationKey> cap = ArgumentCaptor.forClass(OwnerActivationKey.class);
        verify(keyRepo).save(cap.capture());
        OwnerActivationKey saved = cap.getValue();
        // Only the SHA-256 hash is persisted — never the raw key.
        assertEquals(PlatformAdminController.sha256(raw), saved.getKeyHash());
        assertNotEquals(raw, saved.getKeyHash());
        assertEquals(64, saved.getKeyHash().length());
        assertEquals("admin-uid", saved.getCreatedBy());
        assertTrue(saved.getExpiresAt().isAfter(Instant.now().plus(13, ChronoUnit.DAYS)));
    }

    @Test
    void platformAdminCannotRevokeRedeemedKey() {
        login("admin-uid", true);
        OwnerActivationKey k = new OwnerActivationKey();
        k.setId("k1");
        k.setRedeemedAt(Instant.now());
        when(keyRepo.findById("k1")).thenReturn(Optional.of(k));
        var ex = assertThrows(ResponseStatusException.class, () -> controller.revoke("k1"));
        assertEquals(409, ex.getStatusCode().value());
        verify(keyRepo, never()).save(any());
    }

    @Test
    void keyListNeverExposesHashOrRawKey() {
        login("admin-uid", true);
        OwnerActivationKey k = new OwnerActivationKey();
        k.setId("k1");
        k.setKeyHash("deadbeef");
        k.setLabel("Acme");
        k.setCreatedBy("admin-uid");
        k.setExpiresAt(Instant.now().plus(7, ChronoUnit.DAYS));
        k.setRedeemedAt(Instant.now());
        k.setRedeemedBy("owner-uid");
        when(keyRepo.findAllByOrderByCreatedAtDesc()).thenReturn(List.of(k));

        var rows = controller.listKeys();
        assertEquals(1, rows.size());
        Map<String, Object> row = rows.get(0);
        // Contract consumed by ActivationKeys.jsx: redeemed_at/revoked_at timestamps.
        assertFalse(((String) row.get("redeemed_at")).isBlank());
        assertEquals("", row.get("revoked_at"));
        assertEquals("owner-uid", row.get("redeemed_by"));
        assertFalse(row.containsKey("key_hash"));
        assertFalse(row.containsKey("key"));
    }
}
