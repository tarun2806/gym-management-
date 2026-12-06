-- Distinguish public enquiry intent: demo request, gym-owner account, or
-- access to an existing gym. Nullable — activation requests and older
-- enquiries have no type. Values are validated in OnboardingRequestValidator.
ALTER TABLE onboarding_requests
    ADD COLUMN request_type VARCHAR(30) NULL;
