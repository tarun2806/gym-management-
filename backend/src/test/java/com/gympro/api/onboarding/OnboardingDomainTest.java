package com.gympro.api.onboarding;

import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Subphase B domain tests — status machine and public-field validation. */
class OnboardingDomainTest {

    private static Map<String, Object> validBody() {
        Map<String, Object> b = new HashMap<>();
        b.put("full_name", "Test Owner");
        b.put("organization_name", "Test Gym");
        b.put("email", "Owner@Gym.com ");
        b.put("phone", "+91 98765 43210");
        b.put("city", "Bengaluru");
        b.put("branch_count", "2");
        b.put("message", "We need a gym system");
        return b;
    }

    // ── Status transitions ────────────────────────────────────────────────

    @Test
    void forwardChainIsAllowed() {
        assertTrue(OnboardingRequestStatus.NEW.canTransitionTo(OnboardingRequestStatus.CONTACTED));
        assertTrue(OnboardingRequestStatus.CONTACTED.canTransitionTo(OnboardingRequestStatus.UNDER_REVIEW));
        assertTrue(OnboardingRequestStatus.UNDER_REVIEW.canTransitionTo(OnboardingRequestStatus.APPROVED));
        assertTrue(OnboardingRequestStatus.APPROVED.canTransitionTo(OnboardingRequestStatus.ACTIVATION_KEY_ISSUED));
    }

    @Test
    void skippedStepsAreRejected() {
        assertFalse(OnboardingRequestStatus.NEW.canTransitionTo(OnboardingRequestStatus.APPROVED));
        assertFalse(OnboardingRequestStatus.NEW.canTransitionTo(OnboardingRequestStatus.ACTIVATION_KEY_ISSUED));
        assertFalse(OnboardingRequestStatus.CONTACTED.canTransitionTo(OnboardingRequestStatus.COMPLETED));
    }

    @Test
    void completedIsNotAnAdminTransition() {
        // COMPLETED is reachable only via the redemption hook, never via PATCH.
        for (OnboardingRequestStatus s : OnboardingRequestStatus.values()) {
            assertFalse(s.canTransitionTo(OnboardingRequestStatus.COMPLETED),
                    s + " must not transition to COMPLETED via admin update");
        }
    }

    @Test
    void terminalStatesCannotTransition() {
        assertFalse(OnboardingRequestStatus.COMPLETED.canTransitionTo(OnboardingRequestStatus.NEW));
        assertFalse(OnboardingRequestStatus.COMPLETED.canTransitionTo(OnboardingRequestStatus.CONTACTED));
        assertFalse(OnboardingRequestStatus.REJECTED.canTransitionTo(OnboardingRequestStatus.NEW));
        assertFalse(OnboardingRequestStatus.REJECTED.canTransitionTo(OnboardingRequestStatus.APPROVED));
        assertTrue(OnboardingRequestStatus.REJECTED.isTerminal());
        assertTrue(OnboardingRequestStatus.COMPLETED.isTerminal());
    }

    @Test
    void rejectionOnlyBeforeKeyIssuance() {
        assertTrue(OnboardingRequestStatus.NEW.canTransitionTo(OnboardingRequestStatus.REJECTED));
        assertTrue(OnboardingRequestStatus.UNDER_REVIEW.canTransitionTo(OnboardingRequestStatus.REJECTED));
        assertFalse(OnboardingRequestStatus.ACTIVATION_KEY_ISSUED.canTransitionTo(OnboardingRequestStatus.REJECTED));
        // Approved-but-key-not-yet-issued may still be rejected.
        assertTrue(OnboardingRequestStatus.APPROVED.canTransitionTo(OnboardingRequestStatus.REJECTED));
    }

    @Test
    void completionOnlyFromKeyIssued() {
        assertTrue(OnboardingRequestStatus.ACTIVATION_KEY_ISSUED.canComplete());
        assertFalse(OnboardingRequestStatus.APPROVED.canComplete());
        assertFalse(OnboardingRequestStatus.NEW.canComplete());
        assertFalse(OnboardingRequestStatus.COMPLETED.canComplete());
    }

    @Test
    void keyIssuableOnlyWhenApproved() {
        assertTrue(OnboardingRequestStatus.KEY_ISSUABLE.contains(OnboardingRequestStatus.APPROVED));
        assertFalse(OnboardingRequestStatus.KEY_ISSUABLE.contains(OnboardingRequestStatus.UNDER_REVIEW));
        assertFalse(OnboardingRequestStatus.KEY_ISSUABLE.contains(OnboardingRequestStatus.REJECTED));
        assertFalse(OnboardingRequestStatus.KEY_ISSUABLE.contains(OnboardingRequestStatus.COMPLETED));
    }

    @Test
    void openSetExcludesTerminal() {
        assertTrue(OnboardingRequestStatus.OPEN.contains(OnboardingRequestStatus.NEW));
        assertTrue(OnboardingRequestStatus.OPEN.contains(OnboardingRequestStatus.ACTIVATION_KEY_ISSUED));
        assertFalse(OnboardingRequestStatus.OPEN.contains(OnboardingRequestStatus.REJECTED));
        assertFalse(OnboardingRequestStatus.OPEN.contains(OnboardingRequestStatus.COMPLETED));
    }

    @Test
    void parseIsCaseInsensitiveAndSafe() {
        assertEquals(OnboardingRequestStatus.NEW, OnboardingRequestStatus.parse("new"));
        assertEquals(OnboardingRequestStatus.UNDER_REVIEW, OnboardingRequestStatus.parse(" under_review "));
        assertNull(OnboardingRequestStatus.parse("bogus"));
        assertNull(OnboardingRequestStatus.parse(null));
    }

    // ── Validator ─────────────────────────────────────────────────────────

    @Test
    void validRequestNormalizes() {
        var v = OnboardingRequestValidator.validate(validBody());
        assertEquals("Test Owner", v.fullName());
        assertEquals("owner@gym.com", v.email()); // lowercased + trimmed
        assertEquals("Test Gym", v.organizationName());
        assertEquals(2, v.branchCount());
        assertEquals("We need a gym system", v.message());
    }

    @Test
    void missingRequiredFieldsRejected() {
        for (String f : new String[]{"full_name", "organization_name", "email", "phone", "city", "branch_count"}) {
            Map<String, Object> b = validBody();
            b.remove(f);
            assertThrows(ResponseStatusException.class, () -> OnboardingRequestValidator.validate(b), f);
        }
    }

    @Test
    void invalidEmailRejected() {
        for (String bad : new String[]{"not-an-email", "a@b", "a b@c.com", "@x.com", "a@.com"}) {
            Map<String, Object> b = validBody();
            b.put("email", bad);
            assertThrows(ResponseStatusException.class, () -> OnboardingRequestValidator.validate(b), bad);
        }
    }

    @Test
    void invalidPhoneRejected() {
        for (String bad : new String[]{"abc", "123", "+91-abc-1234567", ""}) {
            Map<String, Object> b = validBody();
            b.put("phone", bad);
            assertThrows(ResponseStatusException.class, () -> OnboardingRequestValidator.validate(b), bad);
        }
    }

    @Test
    void branchCountBoundsEnforced() {
        for (String bad : new String[]{"0", "-1", "51", "abc", "1.5"}) {
            Map<String, Object> b = validBody();
            b.put("branch_count", bad);
            assertThrows(ResponseStatusException.class, () -> OnboardingRequestValidator.validate(b), bad);
        }
        Map<String, Object> b = validBody();
        b.put("branch_count", 50);
        assertEquals(50, OnboardingRequestValidator.validate(b).branchCount());
        b.put("branch_count", 1);
        assertEquals(1, OnboardingRequestValidator.validate(b).branchCount());
    }

    @Test
    void oversizedMessageRejected() {
        Map<String, Object> b = validBody();
        b.put("message", "x".repeat(OnboardingRequestValidator.MAX_MESSAGE_LENGTH + 1));
        assertThrows(ResponseStatusException.class, () -> OnboardingRequestValidator.validate(b));
        b.put("message", "x".repeat(OnboardingRequestValidator.MAX_MESSAGE_LENGTH));
        assertDoesNotThrow(() -> OnboardingRequestValidator.validate(b));
    }

    @Test
    void fieldLengthLimitsEnforced() {
        Map<String, Object> b1 = validBody();
        b1.put("full_name", "x".repeat(121));
        assertThrows(ResponseStatusException.class, () -> OnboardingRequestValidator.validate(b1));
        Map<String, Object> b2 = validBody();
        b2.put("organization_name", "x".repeat(161));
        assertThrows(ResponseStatusException.class, () -> OnboardingRequestValidator.validate(b2));
        Map<String, Object> b3 = validBody();
        b3.put("city", "x".repeat(121));
        assertThrows(ResponseStatusException.class, () -> OnboardingRequestValidator.validate(b3));
    }

    @Test
    void blankMessageBecomesNull() {
        Map<String, Object> b = validBody();
        b.put("message", "   ");
        assertNull(OnboardingRequestValidator.validate(b).message());
        b.remove("message");
        assertNull(OnboardingRequestValidator.validate(b).message());
    }

    @Test
    void requestTypeValidatedAndNormalized() {
        assertNull(OnboardingRequestValidator.validate(validBody()).requestType());
        for (String t : new String[]{"DEMO", "OWNER_ACCOUNT", "EXISTING_GYM"}) {
            Map<String, Object> b = validBody();
            b.put("request_type", t.toLowerCase());
            assertEquals(t, OnboardingRequestValidator.validate(b).requestType());
        }
        Map<String, Object> b = validBody();
        b.put("request_type", "PARTNER");
        assertThrows(ResponseStatusException.class, () -> OnboardingRequestValidator.validate(b));
        b.put("request_type", "x".repeat(31));
        assertThrows(ResponseStatusException.class, () -> OnboardingRequestValidator.validate(b));
    }

    // ── Duplicate-detection normalization ────────────────────────────────

    @Test
    void orgNameNormalizationIsCanonical() {
        assertEquals("power fitness", OnboardingRequestValidator.normalizeOrgName("  Power   Fitness  "));
        assertEquals("power fitness", OnboardingRequestValidator.normalizeOrgName("POWER FITNESS"));
        assertEquals("power fitness", OnboardingRequestValidator.normalizeOrgName("Power\tFitness\n"));
        assertEquals("gym & co", OnboardingRequestValidator.normalizeOrgName(" Gym   &  Co "));
        assertNull(OnboardingRequestValidator.normalizeOrgName(null));
        assertEquals("", OnboardingRequestValidator.normalizeOrgName("   "));
    }

    @Test
    void emailNormalizationMatchesOrgNameRule() {
        assertEquals("a@b.com", OnboardingRequestValidator.normalizeEmail("  A@B.com "));
        assertNull(OnboardingRequestValidator.normalizeEmail(null));
    }

    @Test
    void duplicatePairSemantics() {
        // Same normalized email + same normalized org + OPEN status → duplicate.
        // Same email + different org → allowed. Different email + same org → allowed.
        // These three cases are enforced by the composite repository finder
        // findByEmailNormalizedAndOrgNameNormalizedAndStatusIn over OPEN statuses;
        // normalization equality is what makes case/whitespace variants collide.
        String email = OnboardingRequestValidator.normalizeEmail("Owner@Gym.com");
        String orgA = OnboardingRequestValidator.normalizeOrgName("Power Fitness");
        String orgB = OnboardingRequestValidator.normalizeOrgName("Power  Fitness "); // same normalized
        String orgC = OnboardingRequestValidator.normalizeOrgName("Other Gym");
        assertEquals(orgA, orgB);   // whitespace/case variants are the SAME org
        assertNotEquals(orgA, orgC); // different org names differ
        assertEquals(email, OnboardingRequestValidator.normalizeEmail("owner@gym.com"));
        // Terminal statuses are excluded from the OPEN set → resubmission allowed.
        assertFalse(OnboardingRequestStatus.OPEN.contains(OnboardingRequestStatus.REJECTED));
        assertFalse(OnboardingRequestStatus.OPEN.contains(OnboardingRequestStatus.COMPLETED));
    }
}
