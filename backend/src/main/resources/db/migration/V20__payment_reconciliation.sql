-- Payment reconciliation: distinguish historical (pre-GymPro) payment
-- confirmations from new collections, and carry the original payment date.

ALTER TABLE payments
    ADD COLUMN is_historical TINYINT(1) NOT NULL DEFAULT 0,
    ADD COLUMN paid_at DATETIME(3) NULL;
