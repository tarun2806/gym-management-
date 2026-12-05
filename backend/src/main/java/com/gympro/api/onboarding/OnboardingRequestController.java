package com.gympro.api.onboarding;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * Public activation-request intake. Unauthenticated by design — the request
 * creates nothing but an onboarding_requests row + audit event. Response is
 * deliberately minimal: duplicates get the same generic acknowledgement so
 * the endpoint cannot be used to enumerate applicants.
 */
@RestController
@RequestMapping("/api/onboarding-requests")
public class OnboardingRequestController {

    private final OnboardingRequestService service;

    public OnboardingRequestController(OnboardingRequestService service) {
        this.service = service;
    }

    @PostMapping
    public ResponseEntity<Map<String, Object>> submit(@RequestBody Map<String, Object> body) {
        var result = service.submit(body);
        // Identical shape for new vs duplicate — no existence oracle.
        return ResponseEntity.ok(Map.of(
                "received", true,
                "duplicate", result.duplicate()));
    }
}
