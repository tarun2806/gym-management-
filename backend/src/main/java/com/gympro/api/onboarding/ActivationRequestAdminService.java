package com.gympro.api.onboarding;

import com.gympro.api.model.OnboardingRequest;
import com.gympro.api.model.OnboardingRequestEvent;
import com.gympro.api.model.OwnerActivationKey;
import com.gympro.api.platform.PlatformAdminController;
import com.gympro.api.repository.OnboardingRequestEventRepository;
import com.gympro.api.repository.OnboardingRequestRepository;
import com.gympro.api.repository.OwnerActivationKeyRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static com.gympro.api.onboarding.OnboardingRequestStatus.*;

/**
 * Platform-admin operations for ACTIVATION onboarding requests
 * ({@code kind = ACTIVATION}). All methods assume the caller already passed
 * {@code requirePlatformAdmin()} — this service performs no auth checks itself.
 *
 * Mirrors {@link EnquiryAdminService} but scoped to the activation lifecycle.
 * Key issuance (APPROVED → ACTIVATION_KEY_ISSUED) and completion (redemption
 * hook → COMPLETED) are deliberately NOT reachable through the generic update
 * path — they belong to dedicated endpoints/phases.
 */
@Service
public class ActivationRequestAdminService {

    private static final String KIND = KIND_ACTIVATION;
    private static final int MAX_PAGE_SIZE = 100;
    private static final int MAX_NOTE_LENGTH = 4000;
    private static final int KEY_TTL_DAYS = 14;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final OnboardingRequestRepository requestRepository;
    private final OnboardingRequestEventRepository eventRepository;
    private final OwnerActivationKeyRepository keyRepository;

    public ActivationRequestAdminService(OnboardingRequestRepository requestRepository,
                                         OnboardingRequestEventRepository eventRepository,
                                         OwnerActivationKeyRepository keyRepository) {
        this.requestRepository = requestRepository;
        this.eventRepository = eventRepository;
        this.keyRepository = keyRepository;
    }

    /** Paged activation-request list with optional status filter and search. */
    @Transactional(readOnly = true)
    public Page<OnboardingRequest> list(String status, String q, int page, int size) {
        PageRequest pageable = PageRequest.of(Math.max(0, page),
                Math.min(Math.max(1, size), MAX_PAGE_SIZE), Sort.by(Sort.Direction.DESC, "createdAt"));
        String st = status == null ? null : OnboardingRequestStatus.parse(status) == null ? "__INVALID__"
                : OnboardingRequestStatus.parse(status).name();
        boolean activationStatus = st != null && isActivationStatus(OnboardingRequestStatus.parse(st));
        if (status != null && st != null && !activationStatus) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "unknown activation status");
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

    /** Detail + full audit history + linked key metadata (never key material). */
    @Transactional(readOnly = true)
    public Map<String, Object> detail(String id) {
        OnboardingRequest r = requireActivation(id);
        Map<String, Object> out = EnquiryAdminService.summary(r);
        out.put("message", r.getMessage());
        out.put("internal_notes", r.getInternalNotes());
        out.put("assigned_admin_id", r.getAssignedAdminId());
        out.put("activation_key_id", r.getActivationKeyId());
        out.put("key_sent_at", r.getKeySentAt());
        out.put("key_sent_by", r.getKeySentBy());
        out.put("converted_request_id", r.getConvertedRequestId());
        out.put("converted_at", r.getConvertedAt());
        out.put("key", keyMetadata(r.getActivationKeyId()));
        out.put("events", eventRepository.findByRequestIdOrderByCreatedAtAsc(id));
        return out;
    }

    /**
     * Status transition and/or internal-note append. ACTIVATION_KEY_ISSUED and
     * COMPLETED are rejected here — issuance requires the dedicated endpoint
     * (Phase C) and completion only happens via the redemption hook.
     */
    @Transactional
    public Map<String, Object> update(String id, Map<String, Object> body, String adminId) {
        OnboardingRequest r = requireActivation(id);
        Instant now = Instant.now();

        Object statusRaw = body == null ? null : body.get("status");
        if (statusRaw != null) {
            OnboardingRequestStatus target = OnboardingRequestStatus.parse(statusRaw.toString());
            OnboardingRequestStatus current = OnboardingRequestStatus.parse(r.getStatus());
            if (target == null || current == null || !isAdminSettable(target)
                    || !current.canTransitionTo(target, KIND)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "invalid status transition: " + r.getStatus() + " -> " + statusRaw);
            }
            recordEvent(r.getId(), "STATUS_CHANGED", r.getStatus(), target.name(), adminId,
                    "Status updated by platform admin");
            r.setStatus(target.name());
            if (target == CONTACTED) r.setContactedAt(now);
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
        requestRepository.save(r);
        return detail(r.getId());
    }

    /**
     * Manual-contact confirmation: records that the admin personally contacted
     * the applicant (mailto workflow — nothing is sent automatically).
     * Already-CONTACTED is accepted as a no-op confirmation.
     */
    @Transactional
    public Map<String, Object> markContacted(String id, String adminId) {
        OnboardingRequest r = requireActivation(id);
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
                    "Admin confirmed manual contact");
            r.setStatus(CONTACTED.name());
            r.setContactedAt(now);
        }
        r.setUpdatedAt(now);
        requestRepository.save(r);
        return detail(r.getId());
    }

    /**
     * Issue an email-bound activation key for an APPROVED request. The raw key
     * is returned exactly once in this response — only its SHA-256 hash is
     * persisted. The request row is locked (SELECT ... FOR UPDATE) so two
     * concurrent admin calls cannot issue two keys.
     */
    @Transactional
    public Map<String, Object> issueKey(String id, String adminId) {
        OnboardingRequest r = requestRepository.findByIdForUpdate(id)
                .filter(x -> KIND.equals(x.getKind()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "activation request not found"));

        OnboardingRequestStatus current = OnboardingRequestStatus.parse(r.getStatus());
        if (current == null || !KEY_ISSUABLE.contains(current) || r.getActivationKeyId() != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "activation key can only be issued for an approved request without a linked key");
        }
        String intended = r.getEmailNormalized() != null ? r.getEmailNormalized()
                : OnboardingRequestValidator.normalizeEmail(r.getEmail());
        if (intended == null || intended.isBlank()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "request has no usable applicant email");
        }

        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String raw = "gympro_own_" + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);

        Instant now = Instant.now();
        OwnerActivationKey k = new OwnerActivationKey();
        k.setId(UUID.randomUUID().toString());
        k.setKeyHash(PlatformAdminController.sha256(raw));
        k.setLabel(r.getOrganizationName());
        k.setCreatedBy(adminId);
        k.setExpiresAt(now.plus(KEY_TTL_DAYS, ChronoUnit.DAYS));
        k.setIntendedEmail(intended);
        keyRepository.save(k);

        recordEvent(r.getId(), "ACTIVATION_KEY_ISSUED", r.getStatus(), ACTIVATION_KEY_ISSUED.name(), adminId,
                "Activation key " + k.getId() + " issued to applicant email");
        r.setActivationKeyId(k.getId());
        r.setStatus(ACTIVATION_KEY_ISSUED.name());
        r.setUpdatedAt(now);
        requestRepository.save(r);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("request_id", r.getId());
        out.put("activation_key_id", k.getId());
        out.put("key", raw); // returned once — never persisted or logged
        out.put("intended_email", intended);
        out.put("expires_at", k.getExpiresAt());
        out.put("issued_at", now);
        return out;
    }

    /**
     * Record that the admin personally delivered the activation key to the
     * applicant (manual email workflow — nothing is sent automatically).
     * Only valid while the request is ACTIVATION_KEY_ISSUED with a linked key
     * and no prior key_sent_at. Sets key_sent_at/key_sent_by server-side.
     */
    @Transactional
    public Map<String, Object> markKeySent(String id, String adminId) {
        OnboardingRequest r = requireActivation(id);
        if (!ACTIVATION_KEY_ISSUED.name().equals(r.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "key can only be marked sent while status is ACTIVATION_KEY_ISSUED");
        }
        if (r.getActivationKeyId() == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "no activation key linked to this request");
        }
        if (r.getKeySentAt() != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "key already marked as sent");
        }
        Instant now = Instant.now();
        recordEvent(r.getId(), "KEY_SENT", r.getStatus(), r.getStatus(), adminId,
                "Admin confirmed activation key was personally delivered");
        r.setKeySentAt(now);
        r.setKeySentBy(adminId);
        r.setUpdatedAt(now);
        requestRepository.save(r);
        return detail(r.getId());
    }

    /** Real DB counts per activation status for dashboard indicators. */
    @Transactional(readOnly = true)
    public Map<String, Object> stats() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("total", requestRepository.countByKind(KIND));
        for (OnboardingRequestStatus s : new OnboardingRequestStatus[]{
                NEW, CONTACTED, UNDER_REVIEW, APPROVED, ACTIVATION_KEY_ISSUED, REJECTED, COMPLETED}) {
            out.put(s.name().toLowerCase(), requestRepository.countByKindAndStatus(KIND, s.name()));
        }
        return out;
    }

    private boolean isActivationStatus(OnboardingRequestStatus s) {
        return s == NEW || s == CONTACTED || s == UNDER_REVIEW || s == APPROVED
                || s == REJECTED || s == ACTIVATION_KEY_ISSUED || s == COMPLETED;
    }

    /** Statuses the generic PATCH may set — excludes key issuance and completion. */
    private boolean isAdminSettable(OnboardingRequestStatus s) {
        return s == NEW || s == CONTACTED || s == UNDER_REVIEW || s == APPROVED || s == REJECTED;
    }

    private OnboardingRequest requireActivation(String id) {
        return requestRepository.findById(id)
                .filter(r -> KIND.equals(r.getKind()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "activation request not found"));
    }

    /** Safe key metadata for detail view — hash and raw key never exposed. */
    private Map<String, Object> keyMetadata(String activationKeyId) {
        if (activationKeyId == null) return null;
        return keyRepository.findById(activationKeyId)
                .map(k -> {
                    Map<String, Object> m = new LinkedHashMap<String, Object>();
                    m.put("id", k.getId());
                    m.put("label", k.getLabel());
                    m.put("created_by", k.getCreatedBy());
                    m.put("created_at", k.getCreatedAt());
                    m.put("expires_at", k.getExpiresAt());
                    m.put("redeemed_by", k.getRedeemedBy());
                    m.put("redeemed_at", k.getRedeemedAt());
                    m.put("revoked_at", k.getRevokedAt());
                    return (Map<String, Object>) m;
                })
                .orElse(null);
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
}
