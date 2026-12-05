-- Email-bound activation keys (Round 18 Phase C).
-- intended_email binds a request-scoped key to the applicant's normalized email.
-- NULL preserves legacy any-email redemption for pre-existing keys.
-- Single ALTER — TiDB-safe. No index: no query filters keys by email
-- (request linkage lives on onboarding_requests.activation_key_id).
ALTER TABLE owner_activation_keys
    ADD COLUMN intended_email VARCHAR(160) NULL;
