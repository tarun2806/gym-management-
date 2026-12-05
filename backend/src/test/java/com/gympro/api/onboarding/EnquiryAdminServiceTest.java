package com.gympro.api.onboarding;

import com.gympro.api.model.OnboardingRequest;
import com.gympro.api.model.OnboardingRequestEvent;
import com.gympro.api.repository.OnboardingRequestEventRepository;
import com.gympro.api.repository.OnboardingRequestRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Enquiry admin workflow tests — transitions, notes, contact confirmation, conversion. */
class EnquiryAdminServiceTest {

    private OnboardingRequestRepository requestRepo;
    private OnboardingRequestEventRepository eventRepo;
    private EnquiryAdminService service;

    @BeforeEach
    void setUp() {
        requestRepo = mock(OnboardingRequestRepository.class);
        eventRepo = mock(OnboardingRequestEventRepository.class);
        service = new EnquiryAdminService(requestRepo, eventRepo);
        when(requestRepo.save(any(OnboardingRequest.class))).thenAnswer(inv -> inv.getArgument(0));
        when(eventRepo.save(any(OnboardingRequestEvent.class))).thenAnswer(inv -> inv.getArgument(0));
        when(eventRepo.findByRequestIdOrderByCreatedAtAsc(any())).thenReturn(List.of());
    }

    private static OnboardingRequest enquiry(String status) {
        OnboardingRequest r = new OnboardingRequest();
        r.setId("enq-1");
        r.setKind("ENQUIRY");
        r.setStatus(status);
        r.setFullName("Jane Owner");
        r.setOrganizationName("Flex Gym");
        r.setEmail("jane@flexgym.com");
        r.setEmailNormalized("jane@flexgym.com");
        r.setOrgNameNormalized("flex gym");
        r.setPhone("+91 90000 00000");
        r.setCity("Mumbai");
        r.setBranchCount(2);
        r.setCreatedAt(Instant.now());
        r.setUpdatedAt(Instant.now());
        return r;
    }

    @Test
    void detailReturnsEnquiryWithEventsAndNoLeakageForActivationKind() {
        when(requestRepo.findById("enq-1")).thenReturn(Optional.of(enquiry("NEW")));
        Map<String, Object> d = service.detail("enq-1");
        assertEquals("enq-1", d.get("id"));
        assertTrue(d.containsKey("events"));
        assertTrue(d.containsKey("internal_notes"));

        OnboardingRequest activation = enquiry("NEW");
        activation.setId("act-1");
        activation.setKind("ACTIVATION");
        when(requestRepo.findById("act-1")).thenReturn(Optional.of(activation));
        assertThrows(ResponseStatusException.class, () -> service.detail("act-1"));
    }

    @Test
    void validStatusTransitionRecordsEvent() {
        when(requestRepo.findById("enq-1")).thenReturn(Optional.of(enquiry("NEW")));
        service.update("enq-1", Map.of("status", "REVIEWED"), "admin-1");

        ArgumentCaptor<OnboardingRequestEvent> ec = ArgumentCaptor.forClass(OnboardingRequestEvent.class);
        verify(eventRepo).save(ec.capture());
        assertEquals("STATUS_CHANGED", ec.getValue().getEventType());
        assertEquals("NEW", ec.getValue().getPreviousStatus());
        assertEquals("REVIEWED", ec.getValue().getNewStatus());
        assertEquals("admin-1", ec.getValue().getActorId());
    }

    @Test
    void invalidTransitionRejected() {
        when(requestRepo.findById("enq-1")).thenReturn(Optional.of(enquiry("NEW")));
        // NEW -> CONVERTED is not a valid enquiry transition.
        assertThrows(ResponseStatusException.class,
                () -> service.update("enq-1", Map.of("status", "CONVERTED"), "admin-1"));
        // Activation-only status rejected for enquiries.
        assertThrows(ResponseStatusException.class,
                () -> service.update("enq-1", Map.of("status", "APPROVED"), "admin-1"));
    }

    @Test
    void noteAppendsWithAdminStampAndAuditEvent() {
        OnboardingRequest r = enquiry("NEW");
        r.setInternalNotes("earlier note");
        when(requestRepo.findById("enq-1")).thenReturn(Optional.of(r));

        service.update("enq-1", Map.of("note", "Called the owner"), "admin-9");

        assertTrue(r.getInternalNotes().contains("earlier note"));
        assertTrue(r.getInternalNotes().contains("admin:admin-9"));
        assertTrue(r.getInternalNotes().contains("Called the owner"));
        verify(eventRepo).save(argThat(e -> "NOTE_ADDED".equals(e.getEventType())));
    }

    @Test
    void markContactedTransitionsAndStampsTimestamp() {
        OnboardingRequest r = enquiry("REVIEWED");
        when(requestRepo.findById("enq-1")).thenReturn(Optional.of(r));

        service.markContacted("enq-1", "admin-1");

        assertEquals("CONTACTED", r.getStatus());
        assertNotNull(r.getContactedAt());
        verify(eventRepo).save(argThat(e -> "CONTACTED".equals(e.getEventType())
                && "admin-1".equals(e.getActorId())));
    }

    @Test
    void markContactedFromTerminalStatusRejected() {
        when(requestRepo.findById("enq-1")).thenReturn(Optional.of(enquiry("CLOSED")));
        assertThrows(ResponseStatusException.class, () -> service.markContacted("enq-1", "admin-1"));
    }

    @Test
    void convertCreatesLinkedActivationRequest() {
        OnboardingRequest e = enquiry("INTERESTED");
        when(requestRepo.findById("enq-1")).thenReturn(Optional.of(e));

        Map<String, Object> out = service.convert("enq-1", "admin-1");

        ArgumentCaptor<OnboardingRequest> cap = ArgumentCaptor.forClass(OnboardingRequest.class);
        verify(requestRepo, times(2)).save(cap.capture());
        OnboardingRequest activation = cap.getAllValues().get(0);
        assertEquals("ACTIVATION", activation.getKind());
        assertEquals("NEW", activation.getStatus());
        assertEquals("jane@flexgym.com", activation.getEmail());
        assertEquals("Flex Gym", activation.getOrganizationName());
        assertNull(activation.getActivationKeyId());

        assertEquals("CONVERTED", e.getStatus());
        assertEquals(activation.getId(), e.getConvertedRequestId());
        assertNotNull(e.getConvertedAt());
        assertEquals(activation.getId(), out.get("activation_request_id"));
        // SUBMITTED event on the new request + CONVERTED event on the enquiry.
        verify(eventRepo, times(2)).save(any(OnboardingRequestEvent.class));
    }

    @Test
    void convertOnlyFromInterested() {
        when(requestRepo.findById("enq-1")).thenReturn(Optional.of(enquiry("REVIEWED")));
        assertThrows(ResponseStatusException.class, () -> service.convert("enq-1", "admin-1"));
    }

    @Test
    void statsCountsRealRows() {
        when(requestRepo.countByKind("ENQUIRY")).thenReturn(7L);
        when(requestRepo.countByKindAndStatus("ENQUIRY", "NEW")).thenReturn(3L);
        when(requestRepo.countByKindAndStatus("ENQUIRY", "INTERESTED")).thenReturn(1L);
        Map<String, Object> s = service.stats();
        assertEquals(7L, s.get("total"));
        assertEquals(3L, s.get("new"));
        assertEquals(1L, s.get("interested"));
        verify(requestRepo, never()).findAll();
    }

    @Test
    void listPaginatesAndFiltersByStatus() {
        when(requestRepo.findByKindAndStatusOrderByCreatedAtDesc(eq("ENQUIRY"), eq("NEW"), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(enquiry("NEW"))));
        var page = service.list("NEW", null, 0, 20);
        assertEquals(1, page.getTotalElements());

        // Activation-only status is rejected.
        assertThrows(ResponseStatusException.class, () -> service.list("UNDER_REVIEW", null, 0, 20));
        // Garbage status rejected.
        assertThrows(ResponseStatusException.class, () -> service.list("bogus", null, 0, 20));
    }
}
