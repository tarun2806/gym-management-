-- Phase 6: payment idempotency keys + org timezone + subscription history.
-- Additive only; safe on TiDB.

ALTER TABLE payments
    ADD COLUMN idempotency_key VARCHAR(64) NULL,
    ADD COLUMN request_hash VARCHAR(64) NULL;

-- One payment per (org, idempotency key); NULLs are distinct in MySQL.
CREATE UNIQUE INDEX uk_payments_org_idem
    ON payments (organization_id, idempotency_key);

ALTER TABLE organizations
    ADD COLUMN timezone VARCHAR(64) NOT NULL DEFAULT 'Asia/Kolkata';

CREATE TABLE member_subscriptions (
    id VARCHAR(36) NOT NULL PRIMARY KEY,
    organization_id VARCHAR(36) NOT NULL,
    branch_id VARCHAR(36) NULL,
    member_id VARCHAR(36) NOT NULL,
    plan_id VARCHAR(36) NULL,
    plan_name VARCHAR(255) NULL,
    price DECIMAL(12,2) NULL,
    currency VARCHAR(10) NOT NULL DEFAULT 'INR',
    status VARCHAR(20) NOT NULL DEFAULT 'active',
    start_date DATE NULL,
    end_date DATE NULL,
    payment_id VARCHAR(36) NULL,
    created_by VARCHAR(36) NULL,
    created_at DATETIME(6) NULL,
    KEY idx_msub_org (organization_id),
    KEY idx_msub_member (member_id),
    KEY idx_msub_org_status_end (organization_id, status, end_date)
);

-- Backfill: one historical subscription row per member that already has a
-- plan assigned. Status reflects expiry at migration time; Member fields
-- remain the live pointer.
INSERT INTO member_subscriptions
    (id, organization_id, branch_id, member_id, plan_id, plan_name,
     status, start_date, end_date, created_at)
SELECT UUID(), m.organization_id, m.branch_id, m.id, m.plan_id, m.plan_name,
       CASE WHEN m.expiry_date IS NULL OR m.expiry_date >= CURDATE()
            THEN 'active' ELSE 'expired' END,
       m.start_date, m.expiry_date, m.created_at
FROM members m
WHERE m.plan_id IS NOT NULL;
