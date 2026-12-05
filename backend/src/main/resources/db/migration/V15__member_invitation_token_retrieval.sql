-- Encrypted-at-rest copy of the invitation token so staff can re-copy an
-- existing invite link. NULL for invitations created before this migration;
-- those rows fall back to resend (token rotation) for link recovery.
ALTER TABLE member_invitations ADD COLUMN invite_token_enc VARCHAR(512) NULL;
