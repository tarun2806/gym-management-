-- Membership plan pricing, promotional offers, structured benefits,
-- duration/access configuration and global-template provenance.
-- Additive/nullable — safe on TiDB. `price` remains the original price;
-- `discount_price` is the optional promotional price.
ALTER TABLE membership_plans
    ADD COLUMN discount_price DECIMAL(12,2) NULL,
    ADD COLUMN offer_title VARCHAR(200) NULL,
    ADD COLUMN offer_description TEXT NULL,
    ADD COLUMN offer_start_at DATETIME(3) NULL,
    ADD COLUMN offer_end_at DATETIME(3) NULL,
    ADD COLUMN short_description VARCHAR(500) NULL,
    ADD COLUMN benefits JSON NULL,
    ADD COLUMN duration_value INT NULL,
    ADD COLUMN duration_unit VARCHAR(20) NULL,
    ADD COLUMN is_featured TINYINT(1) NOT NULL DEFAULT 0,
    ADD COLUMN access_type VARCHAR(30) NOT NULL DEFAULT 'full',
    ADD COLUMN visit_limit INT NULL,
    ADD COLUMN member_capacity INT NOT NULL DEFAULT 1,
    ADD COLUMN source_template_id VARCHAR(36) NULL,
    ADD COLUMN source_template_version INT NULL,
    ADD COLUMN updated_at DATETIME(3) NULL;

-- Historical purchase-price snapshot: member_subscriptions.price already
-- stores the amount actually paid; these columns preserve what the plan
-- listed and what discount was applied at enrollment time, so later plan
-- edits never rewrite history.
ALTER TABLE member_subscriptions
    ADD COLUMN original_price DECIMAL(12,2) NULL,
    ADD COLUMN discount_amount DECIMAL(12,2) NULL,
    ADD COLUMN offer_title VARCHAR(200) NULL;
