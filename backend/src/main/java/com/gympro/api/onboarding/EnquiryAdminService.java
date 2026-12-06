package com.gympro.api.onboarding;

import com.gympro.api.model.OnboardingRequest;
import com.gympro.api.model.OnboardingRequestEvent;
import com.gympro.api.repository.OnboardingRequestEventRepository;
import com.gympro.api.repository.OnboardingRequestRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static com.gympro.api.onboarding.OnboardingRequestStatus.*;

/**
 * Platform-admin operations for public Contact Us enquiries
 * ({@code kind = ENQUIRY}). All methods assume the caller already passed
 * {@code requirePlatformAdmin()} — this service performs no auth checks itself.
 *
 * Notes are stored on {@code internal_notes} (admin-only field, never exposed
 * publicly) and every mutation appends an audit event.
 */
@Service
public class EnquiryAdminService {

    private static final String KIND = KIND_ENQUIRY;
    private static final int MAX_PAGE_SIZE = 100;
    private static final int MAX_NOTE_LENGTH = 4000;

    private final OnboardingRequestRepository requestRepository;
    private final OnboardingRequestEventRepository eventRepository;

    public EnquiryAdminService(OnboardingRequestRepository requestRepository,
                               OnboardingRequestEventRepository eventRepository) {
        this.requestRepository = requestRepository;
        this.eventRepository = eventRepository;
    }

    /** Paged enquiry list with optional status filter and free-text search. */
    @Transactional(readOnly = true)
    public Page<OnboardingRequest> list(String status, String q, int page, int size) {
        PageRequest pageable = PageRequest.of(Math.max(0, page),
                Math.min(Math.max(1, size), MAX_PAGE_SIZE), Sort.by(Sort.Direction.DESC, "createdAt"));
        String st = status == null ? null : OnboardingRequestStatus.parse(status) == null ? "__INVALID__"
                : OnboardingRequestStatus.parse(status).name();
        boolean enquiryStatus = st != null && isEnquiryStatus(OnboardingRequestStatus.parse(st));
        if (status != null && st != null && !enquiryStatus) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "unknown enquiry status");
        }
        String term = q == null ? null : q.trim();
        boolean hasTerm = term != null && !term.isEmpty();

        if (st != null && hasTerm) {
            return requestRepository.searchByKindAndStatuses(KIND, List.of(st), term, pageable);
        }
        if (st != null) {
            return requestRepository.findByKindAndStatusOrderByCreatedAtDesc(KIND, st, pageable);
        }
        if (hasTerm) {
            return requestRepository.searchByKind(KIND, term, pageable);
        }
        return requestRepository.findByKindOrderByCreatedAtDesc(KIND, pageable);
    }

    /** Detail + full audit history. Internal notes included — admin only. */
    @Transactional(readOnly = true)
    public Map<String, Object> detail(String id) {
        OnboardingRequest r = requireEnquiry(id);
        Map<String, Object> out = summary(r);
        out.put("message", r.getMessage());
        out.put("internal_notes", r.getInternalNotes());
        out.put("assigned_admin_id", r.getAssignedAdminId());
        out.put("activation_key_id", r.getActivationKeyId());
        out.put("converted_request_id", r.getConvertedRequestId());
        out.put("events", eventRepository.findByRequestIdOrderByCreatedAtAsc(id));
        return out;
    }

    /** Status transition and/or internal-note append. */
    @Transactional
    public Map<String, Object> update(String id, Map<String, Object> body, String adminId) {
        OnboardingRequest r = requireEnquiry(id);
        Instant now = Instant.now();

        Object statusRaw = body == null ? null : body.get("status");
        if (statusRaw != null) {
            OnboardingRequestStatus target = OnboardingRequestStatus.parse(statusRaw.toString());
            OnboardingRequestStatus current = OnboardingRequestStatus.parse(r.getStatus());
            if (target == null || current == null || !isEnquiryStatus(target)
                    || !current.canTransitionTo(target, KIND)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "invalid status transition: " + r.getStatus() + " -> " + statusRaw);
            }
            recordEvent(r.getId(), "STATUS_CHANGED", r.getStatus(), target.name(), adminId,
                    "Status updated by platform admin");
            r.setStatus(target.name());
            if (target == CONTACTED) r.setContactedAt(now);
            if (target == CONVERTED) { r.setConvertedAt(now); }
        }

        Object noteRaw = body == null ? null : body.get("note");
        if (noteRaw != null) {
            String note = noteRaw.toString().trim();
            if (note.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "note is empty");
            if (note.length() > MAX_NOTE_LENGTH) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "note is too long");
            }
            String stamped = "[" + now + " admin:" + adminId + "] " + note;
            String existing = r.getInternalNotes();
            r.setInternalNotes(existing == null || existing.isBlank() ? stamped : existing + "\n" + stamped);
            recordEvent(r.getId(), "NOTE_ADDED", r.getStatus(), r.getStatus(), adminId,
                    "Internal note added");
        }

        if (statusRaw == null && noteRaw == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "nothing to update");
        }
        r.setUpdatedAt(now);
        return detail(r.getId());
    }

    /**
     * Manual-contact confirmation: records that the admin personally emailed the
     * applicant (mailto workflow — nothing is sent automatically). Transitions to
     * CONTACTED when the lifecycle allows; already-CONTACTED is accepted as a
     * no-op confirmation.
     */
    @Transactional
    public Map<String, Object> markContacted(String id, String adminId) {
        OnboardingRequest r = requireEnquiry(id);
        OnboardingRequestStatus current = OnboardingRequestStatus.parse(r.getStatus());
        if (current == null) throw new ResponseStatusException(HttpStatus.CONFLICT, "unknown status");
        Instant now = Instant.now();
        if (current == CONTACTED) {
            recordEvent(r.getId(), "CONTACT_CONFIRMED", current.name(), current.name(), adminId,
                    "Admin confirmed follow-up contact");
        } else {
            if (!current.canTransitionTo(CONTACTED, KIND)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "cannot mark as contacted from status " + r.getStatus());
            }
            recordEvent(r.getId(), "CONTACTED", current.name(), CONTACTED.name(), adminId,
                    "Admin confirmed manual email contact");
            r.setStatus(CONTACTED.name());
            r.setContactedAt(now);
        }
        r.setUpdatedAt(now);
        requestRepository.save(r);
        return detail(r.getId());
    }

    /**
     * Convert an INTERESTED enquiry into an ACTIVATION onboarding request so the
     * existing approval → key-issuance → redemption pipeline takes over. The
     * enquiry becomes CONVERTED (terminal) and links to the new request.
     */
    @Transactional
    public Map<String, Object> convert(String id, String adminId) {
        OnboardingRequest e = requireEnquiry(id);
        OnboardingRequestStatus current = OnboardingRequestStatus.parse(e.getStatus());
        if (current == null || !current.canConvert()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "only INTERESTED enquiries can be converted (current: " + e.getStatus() + ")");
        }
        Instant now = Instant.now();

        OnboardingRequest activation = new OnboardingRequest();
        activation.setId(UUID.randomUUID().toString());
        activation.setFullName(e.getFullName());
        activation.setOrganizationName(e.getOrganizationName());
        activation.setEmail(e.getEmail());
        activation.setEmailNormalized(e.getEmailNormalized());
        activation.setOrgNameNormalized(e.getOrgNameNormalized());
        activation.setPhone(e.getPhone());
        activation.setCity(e.getCity());
        activation.setBranchCount(e.getBranchCount());
        activation.setMessage(e.getMessage());
        activation.setKind(KIND_ACTIVATION);
        activation.setStatus(NEW.name());
        activation.setInternalNotes("Converted from enquiry " + e.getId());
        activation.setCreatedAt(now);
        activation.setUpdatedAt(now);
        OnboardingRequest saved = requestRepository.save(activation);

        recordEvent(saved.getId(), "SUBMITTED", null, NEW.name(), adminId,
                "Activation request created by converting enquiry " + e.getId());
        recordEvent(e.getId(), "CONVERTED", current.name(), CONVERTED.name(), adminId,
                "Converted to activation request " + saved.getId());

        e.setStatus(CONVERTED.name());
        e.setConvertedRequestId(saved.getId());
        e.setConvertedAt(now);
        e.setUpdatedAt(now);
        requestRepository.save(e);

        Map<String, Object> out = detail(e.getId());
        out.put("activation_request_id", saved.getId());
        return out;
    }

    /** Real DB counts per enquiry status for dashboard indicators. */
    @Transactional(readOnly = true)
    public Map<String, Object> stats() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("total", requestRepository.countByKind(KIND));
        for (OnboardingRequestStatus s : new OnboardingRequestStatus[]{
                NEW, REVIEWED, CONTACTED, INTERESTED, CONVERTED, NOT_INTERESTED, CLOSED}) {
            out.put(s.name().toLowerCase(), requestRepository.countByKindAndStatus(KIND, s.name()));
        }
        return out;
    }

    private boolean isEnquiryStatus(OnboardingRequestStatus s) {
        return s == NEW || s == REVIEWED || s == CONTACTED || s == INTERESTED
                || s == CONVERTED || s == NOT_INTERESTED || s == CLOSED;
    }

    private OnboardingRequest requireEnquiry(String id) {
        return requestRepository.findById(id)
                .filter(r -> KIND.equals(r.getKind()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "enquiry not found"));
    }

    private void recordEvent(String requestId, String type, String prev, String next,
                             String actorId, String description) {
        OnboardingRequestEvent ev = new OnboardingRequestEvent();
        ev.setId(UUID.randomUUID().toString());
        ev.setRequestId(requestId);
        ev.setEventType(type);
        ev.setPreviousStatus(prev);
        ev.setNewStatus(next);
        ev.setActorId(actorId);
        ev.setDescription(description);
        ev.setCreatedAt(Instant.now());
        eventRepository.save(ev);
    }

    /** Public-safe summary shape for list rows (no notes/events). */
    public static Map<String, Object> summary(OnboardingRequest r) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", r.getId());
        m.put("full_name", r.getFullName());
        m.put("organization_name", r.getOrganizationName());
        m.put("email", r.getEmail());
        m.put("phone", r.getPhone());
        m.put("city", r.getCity());
        m.put("branch_count", r.getBranchCount());
        m.put("request_type", r.getRequestType());
        m.put("status", r.getStatus());
        m.put("created_at", r.getCreatedAt());
        m.put("updated_at", r.getUpdatedAt());
        m.put("contacted_at", r.getContactedAt());
        m.put("converted_at", r.getConvertedAt());
        return m;
    }
}
