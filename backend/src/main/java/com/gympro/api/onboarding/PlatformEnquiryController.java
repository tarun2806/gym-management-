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
 * Platform-admin Contact Enquiries API. Every endpoint requires a
 * platform_admin user; internal notes and audit events are never exposed
 * through any public route.
 */
@RestController
@RequestMapping("/api/platform/enquiries")
public class PlatformEnquiryController {

    private final EnquiryAdminService service;
    private final OrgContextService orgContext;
    private final UserRepository userRepository;

    public PlatformEnquiryController(EnquiryAdminService service,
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

    /** Status transition and/or internal note append: {status?, note?}. */
    @PatchMapping("/{id}")
    public Map<String, Object> update(@PathVariable String id,
                                      @RequestBody Map<String, Object> body) {
        return service.update(id, body, requirePlatformAdmin());
    }

    /** Confirm the admin personally emailed the applicant (no auto-send). */
    @PostMapping("/{id}/mark-contacted")
    public Map<String, Object> markContacted(@PathVariable String id) {
        return service.markContacted(id, requirePlatformAdmin());
    }

    /** Convert an INTERESTED enquiry into an activation request. */
    @PostMapping("/{id}/convert")
    public Map<String, Object> convert(@PathVariable String id) {
        return service.convert(id, requirePlatformAdmin());
    }
}
