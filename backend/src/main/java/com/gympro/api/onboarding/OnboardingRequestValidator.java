package com.gympro.api.onboarding;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Server-side validation and canonicalization for public activation requests.
 * The client is never trusted — every field is re-validated here. Returns a
 * normalized record; throws 400 with a safe field-level message on failure.
 */
public final class OnboardingRequestValidator {

    public static final int MAX_MESSAGE_LENGTH = 2000;
    public static final int MIN_BRANCHES = 1;
    public static final int MAX_BRANCHES = 50;

    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]{1,64}@[^@\\s]{1,190}\\.[^@\\s]{2,}$");
    private static final Pattern PHONE = Pattern.compile("^[+()\\-\\s\\d]{7,20}$");

    private OnboardingRequestValidator() {}

    /** Enquiry intent codes accepted from the public contact form. */
    public static final java.util.Set<String> REQUEST_TYPES = java.util.Set.of(
            "DEMO", "OWNER_ACCOUNT", "EXISTING_GYM");

    /** Normalized, validated submission payload. {@code kind} is ACTIVATION or ENQUIRY. */
    public record ValidatedRequest(String fullName, String organizationName, String email,
                                   String phone, String city, int branchCount, String message,
                                   String kind, String requestType) {}

    public static ValidatedRequest validate(Map<String, Object> body) {
        if (body == null) bad("request body required");
        return new ValidatedRequest(
                required(body, "full_name", 120),
                required(body, "organization_name", 160),
                email(body),
                phone(body),
                required(body, "city", 120),
                branchCount(body),
                optionalMessage(body),
                kind(body),
                requestType(body));
    }

    /** Optional submission kind — defaults to ACTIVATION; anything else is rejected. */
    private static String kind(Map<String, Object> b) {
        Object v = b.get("kind");
        if (v == null) return OnboardingRequestStatus.KIND_ACTIVATION;
        String s = v.toString().trim().toUpperCase();
        if (OnboardingRequestStatus.KIND_ACTIVATION.equals(s)
                || OnboardingRequestStatus.KIND_ENQUIRY.equals(s)) {
            return s;
        }
        bad("unsupported request kind");
        return null; // unreachable
    }

    /** Optional enquiry intent — only meaningful for ENQUIRY submissions. */
    private static String requestType(Map<String, Object> b) {
        Object v = b.get("request_type");
        if (v == null) return null;
        String s = v.toString().trim().toUpperCase();
        if (s.isEmpty()) return null;
        if (!REQUEST_TYPES.contains(s)) bad("unsupported request type");
        return s;
    }

    /** Canonical email form — lowercase, trimmed. Single rule everywhere. */
    public static String normalizeEmail(String raw) {
        return raw == null ? null : raw.trim().toLowerCase();
    }

    /**
     * Canonical organization-name form for duplicate detection: trimmed,
     * internal whitespace collapsed to single spaces, lowercased. Display
     * name is stored separately — this is comparison-only.
     */
    public static String normalizeOrgName(String raw) {
        if (raw == null) return null;
        return raw.trim().replaceAll("\\s+", " ").toLowerCase();
    }

    private static String required(Map<String, Object> b, String field, int maxLen) {
        Object v = b.get(field);
        String s = v != null ? v.toString().trim() : "";
        if (s.isEmpty()) bad(field + " is required");
        if (s.length() > maxLen) bad(field + " is too long");
        return s;
    }

    private static String email(Map<String, Object> b) {
        String s = required(b, "email", 160);
        s = normalizeEmail(s);
        if (!EMAIL.matcher(s).matches()) bad("valid business email is required");
        return s;
    }

    private static String phone(Map<String, Object> b) {
        String s = required(b, "phone", 30);
        if (!PHONE.matcher(s).matches()) bad("valid mobile number is required");
        long digits = s.chars().filter(Character::isDigit).count();
        if (digits < 7 || digits > 15) bad("valid mobile number is required");
        return s;
    }

    private static int branchCount(Map<String, Object> b) {
        Object v = b.get("branch_count");
        int n;
        try {
            n = v == null ? 0 : Integer.parseInt(v.toString().trim());
        } catch (NumberFormatException e) {
            bad("branch_count must be a whole number");
            return 0; // unreachable
        }
        if (n < MIN_BRANCHES || n > MAX_BRANCHES) {
            bad("branch_count must be between " + MIN_BRANCHES + " and " + MAX_BRANCHES);
        }
        return n;
    }

    private static String optionalMessage(Map<String, Object> b) {
        Object v = b.get("message");
        if (v == null) return null;
        String s = v.toString().trim();
        if (s.isEmpty()) return null;
        if (s.length() > MAX_MESSAGE_LENGTH) bad("message is too long");
        return s;
    }

    private static void bad(String msg) {
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, msg);
    }
}
