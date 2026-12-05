package com.gympro.api.onboarding;

import com.gympro.api.model.OnboardingRequest;
import com.gympro.api.model.OnboardingRequestEvent;
import com.gympro.api.repository.OnboardingRequestEventRepository;
import com.gympro.api.repository.OnboardingRequestRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.web.server.ResponseStatusException;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Subphase C service tests — submission, duplicate handling, persistence shape. */
class OnboardingRequestServiceTest {

    private OnboardingRequestRepository requestRepo;
    private OnboardingRequestEventRepository eventRepo;
    private OnboardingRequestService service;

    @BeforeEach
    void setUp() {
        requestRepo = mock(OnboardingRequestRepository.class);
        eventRepo = mock(OnboardingRequestEventRepository.class);
        service = new OnboardingRequestService(requestRepo, eventRepo);
        when(requestRepo.save(any(OnboardingRequest.class))).thenAnswer(inv -> inv.getArgument(0));
        when(eventRepo.save(any(OnboardingRequestEvent.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    private static Map<String, Object> validBody() {
        Map<String, Object> b = new HashMap<>();
        b.put("full_name", "Test Owner");
        b.put("organization_name", "Power   Fitness ");
        b.put("email", "Owner@Gym.com ");
        b.put("phone", "+91 98765 43210");
        b.put("city", "Bengaluru");
        b.put("branch_count", "2");
        b.put("message", "Need a gym system");
        // Attempted privilege/internal fields must be ignored entirely.
        b.put("status", "COMPLETED");
        b.put("internal_notes", "hacked");
        b.put("assigned_admin_id", "evil-admin");
        b.put("role", "platform_admin");
        return b;
    }

    @Test
    void validSubmissionPersistsRequestAndInitialEvent() {
        when(requestRepo.findByKindAndEmailNormalizedAndOrgNameNormalizedAndStatusIn(any(), any(), any(), any()))
                .thenReturn(List.of());

        var result = service.submit(validBody());

        assertFalse(result.duplicate());
        assertNotNull(result.request());
        ArgumentCaptor<OnboardingRequest> rc = ArgumentCaptor.forClass(OnboardingRequest.class);
        verify(requestRepo).save(rc.capture());
        OnboardingRequest saved = rc.getValue();
        assertEquals("NEW", saved.getStatus());
        assertEquals("ACTIVATION", saved.getKind());
        // Display values preserved (trimmed), normalized comparison values stored.
        assertEquals("Power   Fitness", saved.getOrganizationName());
        assertEquals("power fitness", saved.getOrgNameNormalized());
        assertEquals("owner@gym.com", saved.getEmail());
        assertEquals("owner@gym.com", saved.getEmailNormalized());
        assertEquals(2, saved.getBranchCount());
        // Client-supplied privileged fields are never persisted.
        assertNull(saved.getInternalNotes());
        assertNull(saved.getAssignedAdminId());
        assertNull(saved.getActivationKeyId());

        ArgumentCaptor<OnboardingRequestEvent> ec = ArgumentCaptor.forClass(OnboardingRequestEvent.class);
        verify(eventRepo).save(ec.capture());
        OnboardingRequestEvent ev = ec.getValue();
        assertEquals("SUBMITTED", ev.getEventType());
        assertEquals(saved.getId(), ev.getRequestId());
        assertNull(ev.getPreviousStatus());
        assertEquals("NEW", ev.getNewStatus());
    }

    @Test
    void openDuplicateIsNotPersisted() {
        OnboardingRequest existing = new OnboardingRequest();
        existing.setId("existing-id");
        when(requestRepo.findByKindAndEmailNormalizedAndOrgNameNormalizedAndStatusIn(any(), any(), any(), any()))
                .thenReturn(List.of(existing));

        var result = service.submit(validBody());

        assertTrue(result.duplicate());
        assertNull(result.request());
        verify(requestRepo, never()).save(any());
        verify(eventRepo, never()).save(any());
    }

    @Test
    void duplicateLookupUsesNormalizedPairAndOpenStatusesOnly() {
        when(requestRepo.findByKindAndEmailNormalizedAndOrgNameNormalizedAndStatusIn(any(), any(), any(), any()))
                .thenReturn(List.of());
        service.submit(validBody());

        ArgumentCaptor<String> kindCap = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> emailCap = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> orgCap = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<List<String>> statusCap = ArgumentCaptor.forClass(List.class);
        verify(requestRepo).findByKindAndEmailNormalizedAndOrgNameNormalizedAndStatusIn(
                kindCap.capture(), emailCap.capture(), orgCap.capture(), statusCap.capture());

        assertEquals("ACTIVATION", kindCap.getValue());
        assertEquals("owner@gym.com", emailCap.getValue());
        assertEquals("power fitness", orgCap.getValue());
        List<String> statuses = statusCap.getValue();
        assertTrue(statuses.contains("NEW"));
        assertTrue(statuses.contains("ACTIVATION_KEY_ISSUED"));
        // Terminal statuses excluded → resubmission after REJECTED/COMPLETED allowed.
        assertFalse(statuses.contains("REJECTED"));
        assertFalse(statuses.contains("COMPLETED"));
    }

    @Test
    void differentOrgOrEmailProducesSeparateLookup() {
        // Same email, different org → normalized org differs → repo returns empty → new row.
        when(requestRepo.findByKindAndEmailNormalizedAndOrgNameNormalizedAndStatusIn(any(), any(), any(), any()))
                .thenReturn(List.of());
        var b = validBody();
        b.put("organization_name", "Different Gym");
        var result = service.submit(b);
        assertFalse(result.duplicate());
        verify(requestRepo).save(any(OnboardingRequest.class));
    }

    @Test
    void validationFailurePersistsNothing() {
        Map<String, Object> b = validBody();
        b.remove("email");
        assertThrows(ResponseStatusException.class, () -> service.submit(b));
        verify(requestRepo, never()).save(any());
        verify(eventRepo, never()).save(any());
        verify(requestRepo, never()).findByKindAndEmailNormalizedAndOrgNameNormalizedAndStatusIn(any(), any(), any(), any());
    }

    @Test
    void invalidInputVariantsRejectedBeforePersistence() {
        for (String field : List.of("full_name", "phone", "city", "branch_count")) {
            Map<String, Object> b = validBody();
            b.put(field, field.equals("branch_count") ? "999" : "");
            assertThrows(ResponseStatusException.class, () -> service.submit(b), field);
        }
        verify(requestRepo, never()).save(any());
    }
}
