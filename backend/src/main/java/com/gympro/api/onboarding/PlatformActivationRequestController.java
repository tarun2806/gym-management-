package com.gympro.api.onboarding;

import com.gympro.api.auth.OrgContextService;
import com.gympro.api.model.OnboardingRequest;
import com.gympro.api.model.User;
import com.gympro.api.repository.UserRepository;
import com.gympro.api.security.AppUserPrincipal;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

/**
 * Platform-admin Activation Requests API. Every endpoint requires a
 * platform_admin user; scoped to {@code kind = ACTIVATION} requests only.
 * Key issuance and redemption completion are handled by dedicated
 * endpoints/phases — never through the generic PATCH here.
 */
@RestController
@RequestMapping("/api/platform/activation-requests")
public class PlatformActivationRequestController {

    private final ActivationRequestAdminService service;
    private final OrgContextService orgContext;
    private final UserRepository userRepository;

    public PlatformActivationRequestController(ActivationRequestAdminService service,
                                               OrgContextService orgContext,
                                               UserRepository userRepository) {
        this.service = service;
        this.orgContext = orgContext;
        this.userRepository = userRepository;
    }

    private String requirePlatformAdmin() {
        AppUserPrincipal p = orgContext.principal();
        boolean admin = userRepository.findById(p.uid())
                .map(User::isPlatformAdmin).orElse(false);
        if (!admin) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "platform admin required");
        }
        return p.uid();
    }

    /** Paged list. Query params: status, q (search), page, size. */
    @GetMapping
    public Map<String, Object> list(@RequestParam(required = false) String status,
                                    @RequestParam(required = false) String q,
                                    @RequestParam(defaultValue = "0") int page,
                                    @RequestParam(defaultValue = "20") int size) {
        requirePlatformAdmin();
        Page<OnboardingRequest> result = service.list(status, q, page, size);
        List<Map<String, Object>> items = result.getContent().stream()
                .map(EnquiryAdminService::summary).toList();
        return Map.of(
                "items", items,
                "total", result.getTotalElements(),
                "page", result.getNumber(),
                "size", result.getSize(),
                "total_pages", result.getTotalPages());
    }

    @GetMapping("/stats")
    public Map<String, Object> stats() {
        requirePlatformAdmin();
        return service.stats();
    }

    @GetMapping("/{id}")
    public Map<String, Object> detail(@PathVariable String id) {
        requirePlatformAdmin();
        return service.detail(id);
    }

    /** Status transition and/or internal note: {status?, note?}. */
    @PatchMapping("/{id}")
    public Map<String, Object> update(@PathVariable String id,
                                      @RequestBody Map<String, Object> body) {
        return service.update(id, body, requirePlatformAdmin());
    }

    /** Confirm the admin personally contacted the applicant (no auto-send). */
    @PostMapping("/{id}/mark-contacted")
    public Map<String, Object> markContacted(@PathVariable String id) {
        return service.markContacted(id, requirePlatformAdmin());
    }

    /** Issue an email-bound activation key — raw key returned once. APPROVED only. */
    @PostMapping("/{id}/issue-key")
    public Map<String, Object> issueKey(@PathVariable String id) {
        return service.issueKey(id, requirePlatformAdmin());
    }

    /** Confirm the admin personally delivered the key (no auto-send). */
    @PostMapping("/{id}/mark-key-sent")
    public Map<String, Object> markKeySent(@PathVariable String id) {
        return service.markKeySent(id, requirePlatformAdmin());
    }
}
