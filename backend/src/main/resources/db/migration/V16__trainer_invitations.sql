-- Link member_invitations rows to a trainers row so trainer cards can manage
-- their own invitation lifecycle. NULL for member invites and legacy account
-- invites; additive/nullable — safe on TiDB.
ALTER TABLE member_invitations
    ADD COLUMN trainer_id VARCHAR(36) NULL;

CREATE INDEX idx_invite_trainer ON member_invitations(organization_id, trainer_id);
