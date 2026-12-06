-- Link trainer profiles to user accounts so a redeemed trainer invitation
-- resolves to a real trainer identity (portal, assigned clients, plans).
-- Nullable: existing trainer rows stay unlinked until an invite is redeemed
-- or staff assigns the account explicitly. One trainer row per user+org is
-- enforced in application code; the index keeps lookups cheap.
ALTER TABLE trainers
    ADD COLUMN user_id VARCHAR(128) NULL,
    ADD INDEX idx_trainers_user (user_id);
