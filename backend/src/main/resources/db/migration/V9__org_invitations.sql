-- Phase 4: extend member_invitations to also carry staff/trainer account
-- invitations (no member record required) plus optional invitee email and
-- the invited org role. Forward-only, additive/nullable — safe on TiDB.
ALTER TABLE member_invitations
    MODIFY COLUMN member_id VARCHAR(36) NULL,
    ADD COLUMN invite_role VARCHAR(30) NOT NULL DEFAULT 'member',
    ADD COLUMN invite_email VARCHAR(190) NULL;
