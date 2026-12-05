-- Round 17: monthly+annual plan pricing and stable plan codes for idempotent
-- seeding. Forward-only, additive, nullable — safe on TiDB.
-- NOTE: TiDB rejects adding a column and an index on it in one ALTER
-- (error 1072 "column does not exist") — statements are split accordingly.
ALTER TABLE subscription_plans
    ADD COLUMN monthly_price DECIMAL(12,2) NULL;

ALTER TABLE subscription_plans
    ADD COLUMN code VARCHAR(30) NULL;

ALTER TABLE subscription_plans
    ADD UNIQUE KEY uq_plan_code (code);

-- Records which billing interval a subscription payment purchased, so
-- activation extends by the correct duration.
ALTER TABLE subscription_payments
    ADD COLUMN billing_interval VARCHAR(20) NULL;
