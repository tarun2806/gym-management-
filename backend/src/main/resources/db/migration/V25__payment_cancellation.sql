-- Safe cancellation of pending payments: audit fields only. Additive,
-- nullable — safe on TiDB. Completed payments are never touched by this.

ALTER TABLE payments
    ADD COLUMN cancelled_at DATETIME(3) NULL,
    ADD COLUMN cancelled_by VARCHAR(36) NULL,
    ADD COLUMN cancel_reason VARCHAR(500) NULL;
