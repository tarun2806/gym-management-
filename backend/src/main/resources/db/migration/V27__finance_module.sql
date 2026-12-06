-- Finance module hardening: expense payment/cancellation/recurring fields and
-- payroll earning/deduction breakdown + payment audit. All additive and
-- nullable/defaulted — safe on TiDB, no backfill required.

ALTER TABLE expenses
    ADD COLUMN due_date DATE NULL,
    ADD COLUMN paid_date DATE NULL,
    ADD COLUMN payment_reference VARCHAR(100) NULL,
    ADD COLUMN cancelled_at DATETIME(3) NULL,
    ADD COLUMN cancelled_by VARCHAR(36) NULL,
    ADD COLUMN cancel_reason VARCHAR(500) NULL,
    ADD COLUMN recurring TINYINT(1) NOT NULL DEFAULT 0,
    ADD COLUMN recurrence_freq VARCHAR(20) NULL,
    ADD COLUMN notes VARCHAR(500) NULL;

ALTER TABLE payroll_entries
    ADD COLUMN allowances DECIMAL(12,2) NOT NULL DEFAULT 0,
    ADD COLUMN overtime DECIMAL(12,2) NOT NULL DEFAULT 0,
    ADD COLUMN advance_adjustments DECIMAL(12,2) NOT NULL DEFAULT 0,
    ADD COLUMN payment_method VARCHAR(30) NULL,
    ADD COLUMN transaction_reference VARCHAR(100) NULL,
    ADD COLUMN paid_by VARCHAR(36) NULL,
    ADD COLUMN notes VARCHAR(500) NULL;
