-- Member lifecycle: reversible account suspension + payment verification audit
-- + subscription kind for revenue reporting.

ALTER TABLE members
    ADD COLUMN account_status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    ADD COLUMN suspension_reason VARCHAR(500) NULL,
    ADD COLUMN suspended_at DATETIME(3) NULL,
    ADD COLUMN suspended_by VARCHAR(36) NULL;

ALTER TABLE payments
    ADD COLUMN verified_by VARCHAR(36) NULL,
    ADD COLUMN verified_at DATETIME(3) NULL,
    ADD COLUMN member_subscription_id VARCHAR(36) NULL;

ALTER TABLE member_subscriptions
    ADD COLUMN kind VARCHAR(20) NOT NULL DEFAULT 'new';
