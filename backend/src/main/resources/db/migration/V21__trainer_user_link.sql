-- Link trainer profiles to user accounts.
-- Nullable so existing trainer rows remain unlinked.

ALTER TABLE trainers
    ADD COLUMN user_id VARCHAR(128) NULL;

ALTER TABLE trainers
    ADD INDEX idx_trainers_user (user_id);
