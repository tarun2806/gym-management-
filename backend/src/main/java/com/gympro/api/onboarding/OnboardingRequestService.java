package com.gympro.api.onboarding;

import com.gympro.api.model.OnboardingRequest;
import com.gympro.api.model.OnboardingRequestEvent;
import com.gympro.api.repository.OnboardingRequestEventRepository;
import com.gympro.api.repository.OnboardingRequestRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Public activation-request submission. Persists ONLY the request row and its
 * initial audit event — never a user, organization, branch, membership,
 * subscription, or activation key.
 *
 * Duplicate policy: same normalized email + normalized organization name while
 * an OPEN request exists → treated as already received (no new row). Terminal
 * (REJECTED/COMPLETED) requests do not block resubmission.
 *
 * Concurrency: the duplicate check and insert run in one transaction, but
 * InnoDB/TiDB repeatable-read does not prevent a phantom insert — two truly
 * simultaneous submissions of the same pair can both pass the check. The
 * composite index keeps the lookup cheap; residual duplicates are rare,
 * harmless (admin sees two rows), and manually mergeable. A DB-level unique
 * constraint cannot express "open status only" without breaking the approved
 * terminal-resubmission policy, so no constraint was added.
 */
@Service
public class OnboardingRequestService {

    private final OnboardingRequestRepository requestRepository;
    private final OnboardingRequestEventRepository eventRepository;

    public OnboardingRequestService(OnboardingRequestRepository requestRepository,
                                    OnboardingRequestEventRepository eventRepository) {
        this.requestRepository = requestRepository;
        this.eventRepository = eventRepository;
    }

    /** Result of a submission attempt. {@code duplicate} means an open request already exists. */
    public record SubmitResult(OnboardingRequest request, boolean duplicate) {}

    @Transactional
    public SubmitResult submit(Map<String, Object> body) {
        OnboardingRequestValidator.ValidatedRequest v = OnboardingRequestValidator.validate(body);
        String emailNormalized = OnboardingRequestValidator.normalizeEmail(v.email());
        String orgNormalized = OnboardingRequestValidator.normalizeOrgName(v.organizationName());
        List<String> openStatuses = OnboardingRequestStatus.openFor(v.kind()).stream()
                .map(Enum::name).toList();

        var existing = requestRepository
                .findByKindAndEmailNormalizedAndOrgNameNormalizedAndStatusIn(
                        v.kind(), emailNormalized, orgNormalized, openStatuses)
                .stream().findFirst();
        if (existing.isPresent()) {
            return new SubmitResult(null, true);
        }

        Instant now = Instant.now();
        OnboardingRequest r = new OnboardingRequest();
        r.setId(UUID.randomUUID().toString());
        r.setFullName(v.fullName());
        r.setOrganizationName(v.organizationName());
        r.setEmail(emailNormalized);
        r.setEmailNormalized(emailNormalized);
        r.setOrgNameNormalized(orgNormalized);
        r.setPhone(v.phone());
        r.setCity(v.city());
        r.setBranchCount(v.branchCount());
        r.setMessage(v.message());
        r.setRequestType(v.requestType());
        r.setKind(v.kind());
        r.setStatus(OnboardingRequestStatus.NEW.name());
        r.setCreatedAt(now);
        r.setUpdatedAt(now);
        OnboardingRequest saved = requestRepository.save(r);

        OnboardingRequestEvent e = new OnboardingRequestEvent();
        e.setId(UUID.randomUUID().toString());
        e.setRequestId(saved.getId());
        e.setEventType("SUBMITTED");
        e.setPreviousStatus(null);
        e.setNewStatus(OnboardingRequestStatus.NEW.name());
        e.setActorId(null);
        e.setDescription(OnboardingRequestStatus.KIND_ENQUIRY.equals(v.kind())
                ? "Enquiry submitted via public contact form"
                : "Activation request submitted via public form");
        e.setCreatedAt(now);
        eventRepository.save(e);

        return new SubmitResult(saved, false);
    }
}
