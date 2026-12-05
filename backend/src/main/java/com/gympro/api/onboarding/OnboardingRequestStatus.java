package com.gympro.api.onboarding;

import java.util.Map;
import java.util.Set;

/**
 * Onboarding request lifecycle, split by {@code kind}:
 *
 * <ul>
 *   <li>ACTIVATION — controlled onboarding: admin approval → key issuance →
 *       redemption. COMPLETED is terminal and reachable only via
 *       {@link #canComplete()} (the atomic redemption hook).</li>
 *   <li>ENQUIRY — general Contact Us sales enquiry: review → contact →
 *       interested → converted (spawns a linked ACTIVATION request) or closed.
 *       CONVERTED/NOT_INTERESTED/CLOSED are terminal.</li>
 * </ul>
 */
public enum OnboardingRequestStatus {
    // Shared / activation chain
    NEW, CONTACTED, UNDER_REVIEW, APPROVED, REJECTED, ACTIVATION_KEY_ISSUED, COMPLETED,
    // Enquiry-only statuses
    REVIEWED, INTERESTED, CONVERTED, NOT_INTERESTED, CLOSED;

    public static final String KIND_ACTIVATION = "ACTIVATION";
    public static final String KIND_ENQUIRY = "ENQUIRY";

    private static final Map<OnboardingRequestStatus, Set<OnboardingRequestStatus>> ACTIVATION_TRANSITIONS = Map.of(
            NEW, Set.of(CONTACTED, UNDER_REVIEW, REJECTED),
            CONTACTED, Set.of(UNDER_REVIEW, APPROVED, REJECTED),
            UNDER_REVIEW, Set.of(APPROVED, REJECTED),
            APPROVED, Set.of(ACTIVATION_KEY_ISSUED, REJECTED),
            ACTIVATION_KEY_ISSUED, Set.of(),
            REJECTED, Set.of(),
            COMPLETED, Set.of());

    private static final Map<OnboardingRequestStatus, Set<OnboardingRequestStatus>> ENQUIRY_TRANSITIONS = Map.of(
            NEW, Set.of(REVIEWED, CONTACTED, NOT_INTERESTED, CLOSED),
            REVIEWED, Set.of(CONTACTED, INTERESTED, NOT_INTERESTED, CLOSED),
            CONTACTED, Set.of(INTERESTED, NOT_INTERESTED, CLOSED),
            INTERESTED, Set.of(CONVERTED, NOT_INTERESTED, CLOSED),
            CONVERTED, Set.of(),
            NOT_INTERESTED, Set.of(),
            CLOSED, Set.of());

    /** Statuses from which an activation key may be issued (activation kind only). */
    public static final Set<OnboardingRequestStatus> KEY_ISSUABLE = Set.of(APPROVED);

    /** Open (non-terminal) statuses per kind, used for duplicate detection. */
    public static Set<OnboardingRequestStatus> openFor(String kind) {
        if (KIND_ENQUIRY.equals(kind)) {
            return Set.of(NEW, REVIEWED, CONTACTED, INTERESTED);
        }
        return Set.of(NEW, CONTACTED, UNDER_REVIEW, APPROVED, ACTIVATION_KEY_ISSUED);
    }

    /** All open statuses across kinds — kept for callers that don't filter by kind. */
    public static final Set<OnboardingRequestStatus> OPEN =
            Set.of(NEW, CONTACTED, UNDER_REVIEW, APPROVED, ACTIVATION_KEY_ISSUED,
                    REVIEWED, INTERESTED);

    public boolean canTransitionTo(OnboardingRequestStatus target) {
        return canTransitionTo(target, KIND_ACTIVATION);
    }

    public boolean canTransitionTo(OnboardingRequestStatus target, String kind) {
        Map<OnboardingRequestStatus, Set<OnboardingRequestStatus>> map =
                KIND_ENQUIRY.equals(kind) ? ENQUIRY_TRANSITIONS : ACTIVATION_TRANSITIONS;
        return map.getOrDefault(this, Set.of()).contains(target);
    }

    /** Only the redemption hook may complete an activation request. */
    public boolean canComplete() {
        return this == ACTIVATION_KEY_ISSUED;
    }

    /** Enquiry conversion is allowed only from INTERESTED. */
    public boolean canConvert() {
        return this == INTERESTED;
    }

    /** Activation-kind terminal check (legacy no-arg form). */
    public boolean isTerminal() {
        return isTerminalFor(KIND_ACTIVATION);
    }

    public boolean isTerminalFor(String kind) {
        if (KIND_ENQUIRY.equals(kind)) {
            return this == CONVERTED || this == NOT_INTERESTED || this == CLOSED || this == COMPLETED;
        }
        return this == REJECTED || this == COMPLETED || this == CONVERTED || this == NOT_INTERESTED || this == CLOSED;
    }

    public static OnboardingRequestStatus parse(String raw) {
        if (raw == null) return null;
        try {
            return valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
