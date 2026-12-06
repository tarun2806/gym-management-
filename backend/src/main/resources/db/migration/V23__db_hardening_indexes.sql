-- Database hardening: align trainer user-link type with users.id and add
-- missing lookup indexes for hot query paths. Additive/index-only — safe on
-- TiDB, no data changes.

-- trainers.user_id references users.id (VARCHAR(36)); V21 used VARCHAR(128).
ALTER TABLE trainers
    MODIFY COLUMN user_id VARCHAR(36) NULL;

-- Member payment history and subscription-linked payment lookups.
CREATE INDEX idx_payments_member ON payments (member_id);
CREATE INDEX idx_payments_member_sub ON payments (member_subscription_id);

-- Member class-booking history (existing index leads with class_id).
CREATE INDEX idx_bookings_member ON class_bookings (member_id);

-- Pending-invite dedupe lookups filter (org, email, role) and (org, member).
CREATE INDEX idx_invites_org_email_role
    ON member_invitations (organization_id, invite_email, invite_role);
CREATE INDEX idx_invites_org_member
    ON member_invitations (organization_id, member_id);
