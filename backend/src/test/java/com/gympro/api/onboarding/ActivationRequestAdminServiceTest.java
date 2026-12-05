package com.gympro.api.onboarding;

import com.gympro.api.model.OnboardingRequest;
import com.gympro.api.model.OnboardingRequestEvent;
import com.gympro.api.model.OwnerActivationKey;
import com.gympro.api.repository.OnboardingRequestEventRepository;
import com.gympro.api.repository.OnboardingRequestRepository;
import com.gympro.api.repository.OwnerActivationKeyRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Activation-request admin tests — kind scoping, transitions, notes, contact. */
class ActivationRequestAdminServiceTest {

    private OnboardingRequestRepository requestRepo;
    private OnboardingRequestEventRepository eventRepo;
    private OwnerActivationKeyRepository keyRepo;
    private ActivationRequestAdminService service;

    @BeforeEach
    void setUp() {
        requestRepo = mock(OnboardingRequestRepository.class);
        eventRepo = mock(OnboardingRequestEventRepository.class);
        keyRepo = mock(OwnerActivationKeyRepository.class);
        service = new ActivationRequestAdminService(requestRepo, eventRepo, keyRepo);
        when(requestRepo.save(any(OnboardingRequest.class))).thenAnswer(inv -> inv.getArgument(0));
        when(eventRepo.save(any(OnboardingRequestEvent.class))).thenAnswer(inv -> inv.getArgument(0));
        when(eventRepo.findByRequestIdOrderByCreatedAtAsc(any())).thenReturn(List.of());
        when(keyRepo.findById(any())).thenReturn(Optional.empty());
        when(keyRepo.save(any(OwnerActivationKey.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    private static OnboardingRequest activation(String status) {
        OnboardingRequest r = new OnboardingRequest();
        r.setId("act-1");
        r.setKind("ACTIVATION");
        r.setStatus(status);
        r.setFullName("Raj Owner");
        r.setOrganizationName("Iron Works Gym");
        r.setEmail("raj@ironworks.in");
        r.setEmailNormalized("raj@ironworks.in");
        r.setOrgNameNormalized("iron works gym");
        r.setPhone("+91 90000 00001");
        r.setCity("Delhi");
        r.setBranchCount(1);
        r.setCreatedAt(Instant.now());
        r.setUpdatedAt(Instant.now());
        return r;
    }

    @Test
    void detailReturnsActivationRequestWithKeyMetadataAndNoHash() {
        OnboardingRequest r = activation("ACTIVATION_KEY_ISSUED");
        r.setActivationKeyId("key-1");
        when(requestRepo.findById("act-1")).thenReturn(Optional.of(r));
        OwnerActivationKey k = new OwnerActivationKey();
        k.setId("key-1");
        k.setKeyHash("deadbeef");
        k.setLabel("Iron Works");
        k.setCreatedBy("admin-1");
        k.setExpiresAt(Instant.now().plusSeconds(86400));
        when(keyRepo.findById("key-1")).thenReturn(Optional.of(k));

        Map<String, Object> d = service.detail("act-1");
        assertEquals("act-1", d.get("id"));
        assertTrue(d.containsKey("events"));
        assertTrue(d.containsKey("internal_notes"));
        assertEquals("key-1", d.get("activation_key_id"));
        @SuppressWarnings("unchecked")
        Map<String, Object> km = (Map<String, Object>) d.get("key");
        assertNotNull(km);
        assertEquals("key-1", km.get("id"));
        assertFalse(km.containsKey("key_hash"));
        assertFalse(km.containsKey("keyHash"));
    }

    @Test
    void detailRejectsEnquiryKindAndUnknownId() {
        OnboardingRequest e = activation("NEW");
        e.setId("enq-1");
        e.setKind("ENQUIRY");
        when(requestRepo.findById("enq-1")).thenReturn(Optional.of(e));
        var ex = assertThrows(ResponseStatusException.class, () -> service.detail("enq-1"));
        assertEquals(404, ex.getStatusCode().value());
        when(requestRepo.findById("nope")).thenReturn(Optional.empty());
        assertThrows(ResponseStatusException.class, () -> service.detail("nope"));
    }

    @Test
    void validActivationTransitions() {
        // NEW -> UNDER_REVIEW
        when(requestRepo.findById("act-1")).thenReturn(Optional.of(activation("NEW")));
        service.update("act-1", Map.of("status", "UNDER_REVIEW"), "admin-1");
        // UNDER_REVIEW -> APPROVED
        when(requestRepo.findById("act-1")).thenReturn(Optional.of(activation("UNDER_REVIEW")));
        service.update("act-1", Map.of("status", "APPROVED"), "admin-1");
        // APPROVED -> REJECTED remains allowed
        when(requestRepo.findById("act-1")).thenReturn(Optional.of(activation("APPROVED")));
        service.update("act-1", Map.of("status", "REJECTED"), "admin-1");
        verify(eventRepo, times(3)).save(argThat(e -> "STATUS_CHANGED".equals(e.getEventType())));
    }

    @Test
    void patchCannotReachKeyIssuedOrCompleted() {
        // APPROVED -> ACTIVATION_KEY_ISSUED must go through the dedicated endpoint.
        when(requestRepo.findById("act-1")).thenReturn(Optional.of(activation("APPROVED")));
        var ex = assertThrows(ResponseStatusException.class,
                () -> service.update("act-1", Map.of("status", "ACTIVATION_KEY_ISSUED"), "admin-1"));
        assertEquals(409, ex.getStatusCode().value());
        // COMPLETED is never admin-settable from any state.
        when(requestRepo.findById("act-1")).thenReturn(Optional.of(activation("ACTIVATION_KEY_ISSUED")));
        assertThrows(ResponseStatusException.class,
                () -> service.update("act-1", Map.of("status", "COMPLETED"), "admin-1"));
        // Enquiry-only statuses rejected for activation requests.
        when(requestRepo.findById("act-1")).thenReturn(Optional.of(activation("NEW")));
        assertThrows(ResponseStatusException.class,
                () -> service.update("act-1", Map.of("status", "INTERESTED"), "admin-1"));
    }

    @Test
    void rejectedIsTerminal() {
        when(requestRepo.findById("act-1")).thenReturn(Optional.of(activation("REJECTED")));
        assertThrows(ResponseStatusException.class,
                () -> service.update("act-1", Map.of("status", "APPROVED"), "admin-1"));
        assertThrows(ResponseStatusException.class, () -> service.markContacted("act-1", "admin-1"));
    }

    @Test
    void noteAppendsWithAdminStampAndAuditEvent() {
        OnboardingRequest r = activation("NEW");
        r.setInternalNotes("earlier note");
        when(requestRepo.findById("act-1")).thenReturn(Optional.of(r));

        service.update("act-1", Map.of("note", "Spoke to owner"), "admin-9");

        assertTrue(r.getInternalNotes().contains("earlier note"));
        assertTrue(r.getInternalNotes().contains("admin:admin-9"));
        assertTrue(r.getInternalNotes().contains("Spoke to owner"));
        verify(eventRepo).save(argThat(e -> "NOTE_ADDED".equals(e.getEventType())));
    }

    @Test
    void markContactedTransitionsStampsTimestamp() {
        OnboardingRequest r = activation("NEW");
        when(requestRepo.findById("act-1")).thenReturn(Optional.of(r));

        service.markContacted("act-1", "admin-1");

        assertEquals("CONTACTED", r.getStatus());
        assertNotNull(r.getContactedAt());
        verify(eventRepo).save(argThat(e -> "CONTACTED".equals(e.getEventType())
                && "admin-1".equals(e.getActorId())));
    }

    @Test
    void markContactedFromUnderReviewRejected() {
        // Activation lifecycle: UNDER_REVIEW cannot go back to CONTACTED.
        when(requestRepo.findById("act-1")).thenReturn(Optional.of(activation("UNDER_REVIEW")));
        var ex = assertThrows(ResponseStatusException.class, () -> service.markContacted("act-1", "admin-1"));
        assertEquals(409, ex.getStatusCode().value());
    }

    @Test
    void markContactedAlreadyContactedIsNoOpConfirmation() {
        OnboardingRequest r = activation("CONTACTED");
        when(requestRepo.findById("act-1")).thenReturn(Optional.of(r));

        service.markContacted("act-1", "admin-1");

        assertEquals("CONTACTED", r.getStatus());
        verify(eventRepo).save(argThat(e -> "CONTACT_CONFIRMED".equals(e.getEventType())));
    }

    @Test
    void listAndStatsScopedToActivationKind() {
        // Repository is always queried with KIND_ACTIVATION — verify no cross-kind leak.
        service.list(null, null, 0, 20);
        verify(requestRepo).findByKindOrderByCreatedAtDesc(eq("ACTIVATION"), any());
        service.list("NEW", "gym", 0, 20);
        verify(requestRepo).searchByKindAndStatuses(eq("ACTIVATION"), eq(List.of("NEW")), eq("gym"), any());
        // Enquiry-only status must be rejected for activation list.
        var badStatus = assertThrows(ResponseStatusException.class,
                () -> service.list("INTERESTED", null, 0, 20));
        assertEquals(400, badStatus.getStatusCode().value());
        verify(requestRepo, never()).findByKindAndStatusOrderByCreatedAtDesc(eq("ACTIVATION"), eq("INTERESTED"), any());

        when(requestRepo.countByKind("ACTIVATION")).thenReturn(5L);
        when(requestRepo.countByKindAndStatus(eq("ACTIVATION"), anyString())).thenReturn(1L);
        Map<String, Object> s = service.stats();
        assertEquals(5L, s.get("total"));
        assertTrue(s.containsKey("under_review"));
        assertTrue(s.containsKey("activation_key_issued"));
        assertTrue(s.containsKey("completed"));
        assertFalse(s.containsKey("interested"));
        verify(requestRepo).countByKind("ACTIVATION");
    }

    @Test
    void updateWithNeitherStatusNorNoteRejected() {
        when(requestRepo.findById("act-1")).thenReturn(Optional.of(activation("NEW")));
        assertThrows(ResponseStatusException.class,
                () -> service.update("act-1", Map.of(), "admin-1"));
        assertThrows(ResponseStatusException.class,
                () -> service.update("act-1", null, "admin-1"));
    }

    // ---- Key issuance (Phase C) ----

    @Test
    void issueKeyCreatesBoundKeyAndTransitions() {
        OnboardingRequest r = activation("APPROVED");
        when(requestRepo.findByIdForUpdate("act-1")).thenReturn(Optional.of(r));

        Map<String, Object> out = service.issueKey("act-1", "admin-1");

        String raw = (String) out.get("key");
        assertTrue(raw.startsWith("gympro_own_"));
        assertEquals("raj@ironworks.in", out.get("intended_email"));
        assertEquals("act-1", out.get("request_id"));
        assertNotNull(out.get("expires_at"));

        var keyCap = org.mockito.ArgumentCaptor.forClass(OwnerActivationKey.class);
        verify(keyRepo).save(keyCap.capture());
        OwnerActivationKey k = keyCap.getValue();
        assertEquals("raj@ironworks.in", k.getIntendedEmail());
        assertEquals("admin-1", k.getCreatedBy());
        assertEquals(com.gympro.api.platform.PlatformAdminController.sha256(raw), k.getKeyHash());
        assertNotEquals(raw, k.getKeyHash());
        assertTrue(k.getExpiresAt().isAfter(java.time.Instant.now().plus(13, java.time.temporal.ChronoUnit.DAYS)));

        assertEquals("ACTIVATION_KEY_ISSUED", r.getStatus());
        assertEquals(k.getId(), r.getActivationKeyId());
        verify(eventRepo).save(argThat(e -> "ACTIVATION_KEY_ISSUED".equals(e.getEventType())
                && "APPROVED".equals(e.getPreviousStatus())
                && "ACTIVATION_KEY_ISSUED".equals(e.getNewStatus())));
        // Raw key must never appear in the persisted entity or events.
        assertFalse(k.getKeyHash().contains(raw));
    }

    @Test
    void issueKeyRejectsNonApprovedAndLinkedRequests() {
        for (String st : new String[]{"NEW", "CONTACTED", "UNDER_REVIEW", "REJECTED",
                "ACTIVATION_KEY_ISSUED", "COMPLETED"}) {
            when(requestRepo.findByIdForUpdate("act-1")).thenReturn(Optional.of(activation(st)));
            var ex = assertThrows(ResponseStatusException.class,
                    () -> service.issueKey("act-1", "admin-1"));
            assertEquals(409, ex.getStatusCode().value(), "status " + st);
        }
        OnboardingRequest already = activation("APPROVED");
        already.setActivationKeyId("existing-key");
        when(requestRepo.findByIdForUpdate("act-1")).thenReturn(Optional.of(already));
        assertThrows(ResponseStatusException.class, () -> service.issueKey("act-1", "admin-1"));
        verify(keyRepo, never()).save(any());
    }

    @Test
    void issueKeyRejectsEnquiryKindAndMissingEmail() {
        OnboardingRequest e = activation("APPROVED");
        e.setKind("ENQUIRY");
        when(requestRepo.findByIdForUpdate("enq-x")).thenReturn(Optional.of(e));
        var ex = assertThrows(ResponseStatusException.class, () -> service.issueKey("enq-x", "admin-1"));
        assertEquals(404, ex.getStatusCode().value());

        OnboardingRequest noEmail = activation("APPROVED");
        noEmail.setEmail(null);
        noEmail.setEmailNormalized(null);
        when(requestRepo.findByIdForUpdate("act-1")).thenReturn(Optional.of(noEmail));
        assertThrows(ResponseStatusException.class, () -> service.issueKey("act-1", "admin-1"));
        verify(keyRepo, never()).save(any());
    }

    // ---- Mark key sent (Phase E) ----

    private OnboardingRequest issuedWithKey(String keySentAt) {
        OnboardingRequest r = activation("ACTIVATION_KEY_ISSUED");
        r.setActivationKeyId("key-1");
        if (keySentAt != null) {
            r.setKeySentAt(Instant.parse(keySentAt));
            r.setKeySentBy("admin-0");
        }
        return r;
    }

    @Test
    void markKeySentStampsTimestampAndAdminWithAuditEvent() {
        OnboardingRequest r = issuedWithKey(null);
        when(requestRepo.findById("act-1")).thenReturn(Optional.of(r));

        service.markKeySent("act-1", "admin-7");

        assertNotNull(r.getKeySentAt());
        assertEquals("admin-7", r.getKeySentBy());
        assertEquals("ACTIVATION_KEY_ISSUED", r.getStatus()); // status unchanged
        verify(eventRepo).save(argThat(e -> "KEY_SENT".equals(e.getEventType())
                && "admin-7".equals(e.getActorId())
                && "ACTIVATION_KEY_ISSUED".equals(e.getNewStatus())));
    }

    @Test
    void markKeySentRejectsWrongStatusMissingKeyAndDuplicates() {
        // Wrong status (APPROVED, not yet issued).
        when(requestRepo.findById("act-1")).thenReturn(Optional.of(activation("APPROVED")));
        assertEquals(409, assertThrows(ResponseStatusException.class,
                () -> service.markKeySent("act-1", "admin-1")).getStatusCode().value());

        // KEY_ISSUED status but no linked key.
        OnboardingRequest noKey = activation("ACTIVATION_KEY_ISSUED");
        when(requestRepo.findById("act-1")).thenReturn(Optional.of(noKey));
        assertEquals(409, assertThrows(ResponseStatusException.class,
                () -> service.markKeySent("act-1", "admin-1")).getStatusCode().value());

        // Already sent — duplicate marking rejected.
        when(requestRepo.findById("act-1")).thenReturn(Optional.of(issuedWithKey("2026-12-04T00:00:00Z")));
        assertEquals(409, assertThrows(ResponseStatusException.class,
                () -> service.markKeySent("act-1", "admin-1")).getStatusCode().value());

        // ENQUIRY kind → 404.
        OnboardingRequest e = issuedWithKey(null);
        e.setId("enq-1");
        e.setKind("ENQUIRY");
        when(requestRepo.findById("enq-1")).thenReturn(Optional.of(e));
        assertEquals(404, assertThrows(ResponseStatusException.class,
                () -> service.markKeySent("enq-1", "admin-1")).getStatusCode().value());
    }

    @Test
    void markKeySentNeverReturnsRawKeyMaterial() {
        when(requestRepo.findById("act-1")).thenReturn(Optional.of(issuedWithKey(null)));
        Map<String, Object> out = service.markKeySent("act-1", "admin-1");
        assertEquals("key-1", out.get("activation_key_id"));
        // "key" is metadata only — must never contain hash or raw material.
        @SuppressWarnings("unchecked")
        Map<String, Object> km = (Map<String, Object>) out.get("key");
        if (km != null) {
            assertFalse(km.containsKey("key_hash"));
            assertFalse(km.containsKey("keyHash"));
        }
    }
}
