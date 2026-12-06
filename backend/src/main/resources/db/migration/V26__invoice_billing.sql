-- Invoice billing workflow: link ledger payments to invoices and carry
-- invoice-level discount + cancellation audit fields. Additive, nullable —
-- safe on TiDB.

ALTER TABLE payments
    ADD COLUMN invoice_id VARCHAR(36) NULL;

CREATE INDEX idx_payments_invoice ON payments (invoice_id);

ALTER TABLE invoices
    ADD COLUMN discount_amount DECIMAL(12,2) NULL,
    ADD COLUMN cancelled_at DATETIME(3) NULL,
    ADD COLUMN cancelled_by VARCHAR(36) NULL,
    ADD COLUMN cancel_reason VARCHAR(500) NULL;
