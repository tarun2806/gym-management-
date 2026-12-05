-- Global membership template catalogue. Read-only reference data for all
-- organizations; owners import copies into their own membership_plans.
-- Platform admins manage rows via /api/platform/membership-plan-templates.
CREATE TABLE membership_plan_templates (
    id VARCHAR(36) NOT NULL PRIMARY KEY,
    code VARCHAR(50) NOT NULL,
    name VARCHAR(200) NOT NULL,
    short_description VARCHAR(500) NULL,
    description TEXT NULL,
    benefits JSON NULL,
    reference_price DECIMAL(12,2) NOT NULL,
    currency VARCHAR(10) NOT NULL DEFAULT 'INR',
    duration_value INT NOT NULL,
    duration_unit VARCHAR(20) NOT NULL,
    member_capacity INT NOT NULL DEFAULT 1,
    access_type VARCHAR(30) NOT NULL DEFAULT 'full',
    visit_limit INT NULL,
    version INT NOT NULL DEFAULT 1,
    status VARCHAR(20) NOT NULL DEFAULT 'active',
    created_at DATETIME(3) NULL,
    updated_at DATETIME(3) NULL,
    UNIQUE KEY uq_mpt_code (code)
) ENGINE=InnoDB;

-- Initial catalogue. Prices are illustrative reference defaults — owners
-- customize freely after import. Idempotent: skips codes that already exist.
INSERT INTO membership_plan_templates
    (id, code, name, short_description, description, benefits, reference_price,
     duration_value, duration_unit, member_capacity, access_type, visit_limit,
     version, status, created_at, updated_at)
SELECT * FROM (
    SELECT UUID() AS id, 'day_pass' AS code, 'Day Pass' AS name,
        'Single-day gym access' AS short_description,
        'One-day pass for occasional visitors and trial sessions.' AS description,
        JSON_ARRAY('Gym floor access','Locker access') AS benefits,
        199.00 AS reference_price, 1 AS duration_value, 'day' AS duration_unit,
        1 AS member_capacity, 'full' AS access_type, NULL AS visit_limit,
        1 AS version, 'active' AS status, NOW(3) AS created_at, NOW(3) AS updated_at
    UNION ALL SELECT UUID(), 'weekly_pass', 'Weekly Pass',
        'Seven-day unlimited access',
        'One week of full gym access — ideal for short stays and events.',
        JSON_ARRAY('Gym floor access','Group classes'),
        599.00, 7, 'day', 1, 'full', NULL, 1, 'active', NOW(3), NOW(3)
    UNION ALL SELECT UUID(), 'student', 'Student Membership',
        'Discounted plan for students',
        'Verified students get reduced pricing on monthly access.',
        JSON_ARRAY('Gym floor access','Group classes','Student discount'),
        999.00, 1, 'month', 1, 'full', NULL, 1, 'active', NOW(3), NOW(3)
    UNION ALL SELECT UUID(), 'off_peak', 'Off-Peak Membership',
        'Access during off-peak hours',
        'Budget-friendly plan for workouts outside peak hours.',
        JSON_ARRAY('Off-peak gym access','Locker access'),
        999.00, 1, 'month', 1, 'restricted', 20, 1, 'active', NOW(3), NOW(3)
    UNION ALL SELECT UUID(), 'monthly', 'Monthly Membership',
        'Full access, billed monthly',
        'Standard monthly membership with full gym access.',
        JSON_ARRAY('Gym floor access','Group classes','Locker access'),
        1499.00, 1, 'month', 1, 'full', NULL, 1, 'active', NOW(3), NOW(3)
    UNION ALL SELECT UUID(), 'quarterly', 'Quarterly Membership',
        'Three months of full access',
        'Quarterly plan — better value than three monthly renewals.',
        JSON_ARRAY('Gym floor access','Group classes','Locker access'),
        3999.00, 3, 'month', 1, 'full', NULL, 1, 'active', NOW(3), NOW(3)
    UNION ALL SELECT UUID(), 'half_yearly', 'Half-Yearly Membership',
        'Six months of full access',
        'Half-year plan with priority class booking.',
        JSON_ARRAY('Gym floor access','Group classes','Priority booking','Locker access'),
        6999.00, 6, 'month', 1, 'full', NULL, 1, 'active', NOW(3), NOW(3)
    UNION ALL SELECT UUID(), 'annual', 'Annual Membership',
        'Twelve months of full access',
        'Annual membership — best value for committed members.',
        JSON_ARRAY('Gym floor access','Group classes','Priority booking','Guest passes','Locker access'),
        11999.00, 12, 'month', 1, 'full', NULL, 1, 'active', NOW(3), NOW(3)
    UNION ALL SELECT UUID(), 'couple', 'Couple Membership',
        'Access for two members',
        'Shared monthly plan for two gym members.',
        JSON_ARRAY('Gym floor access','Group classes','Locker access'),
        2499.00, 1, 'month', 2, 'full', NULL, 1, 'active', NOW(3), NOW(3)
    UNION ALL SELECT UUID(), 'family', 'Family Membership',
        'Access for up to four members',
        'Family plan covering up to four linked members.',
        JSON_ARRAY('Gym floor access','Group classes','Locker access','Family add-on pricing'),
        3999.00, 1, 'month', 4, 'full', NULL, 1, 'active', NOW(3), NOW(3)
) AS seed
WHERE NOT EXISTS (
    SELECT 1 FROM membership_plan_templates t WHERE t.code = seed.code
);
