-- Phase 5: payment-method/reference/audit fields and richer membership-plan
-- attributes. Forward-only, additive/nullable — safe on TiDB.
ALTER TABLE payments
    ADD COLUMN payment_method VARCHAR(30) NULL,
    ADD COLUMN transaction_ref VARCHAR(100) NULL,
    ADD COLUMN recorded_by VARCHAR(36) NULL;

ALTER TABLE membership_plans
    ADD COLUMN description TEXT NULL,
    ADD COLUMN currency VARCHAR(10) NOT NULL DEFAULT 'INR',
    ADD COLUMN billing_type VARCHAR(20) NOT NULL DEFAULT 'one_time';
