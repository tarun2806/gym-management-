-- Round 17: request-based organization onboarding.
-- Public applicants submit activation requests; only platform admins can
-- review, approve and issue activation keys. Additive, forward-only.

CREATE TABLE IF NOT EXISTS onboarding_requests (
    id                  VARCHAR(36)  NOT NULL PRIMARY KEY,
    full_name           VARCHAR(120) NOT NULL,
    organization_name   VARCHAR(160) NOT NULL,
    email               VARCHAR(160) NOT NULL,
    email_normalized    VARCHAR(160) NOT NULL,
    org_name_normalized VARCHAR(160) NOT NULL,
    phone               VARCHAR(30)  NOT NULL,
    city                VARCHAR(120) NOT NULL,
    branch_count        INT          NOT NULL,
    message             TEXT         NULL,
    kind                VARCHAR(20)  NOT NULL DEFAULT 'ACTIVATION',
    status              VARCHAR(30)  NOT NULL DEFAULT 'NEW',
    internal_notes      TEXT         NULL,
    assigned_admin_id   VARCHAR(36)  NULL,
    activation_key_id   VARCHAR(36)  NULL,
    key_sent_at         DATETIME(6)  NULL,
    key_sent_by         VARCHAR(36)  NULL,
    contacted_at        DATETIME(6)  NULL,
    approved_at         DATETIME(6)  NULL,
    completed_at        DATETIME(6)  NULL,
    converted_request_id VARCHAR(36) NULL,
    converted_at        DATETIME(6)  NULL,
    created_at          DATETIME(6)  NOT NULL,
    updated_at          DATETIME(6)  NOT NULL,
    KEY idx_onbr_status (status),
    KEY idx_onbr_email (email),
    KEY idx_onbr_dedupe (kind, email_normalized, org_name_normalized),
    KEY idx_onbr_created (created_at),
    CONSTRAINT fk_onbr_key FOREIGN KEY (activation_key_id) REFERENCES owner_activation_keys(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS onboarding_request_events (
    id              VARCHAR(36)  NOT NULL PRIMARY KEY,
    request_id      VARCHAR(36)  NOT NULL,
    event_type      VARCHAR(40)  NOT NULL,
    previous_status VARCHAR(30)  NULL,
    new_status      VARCHAR(30)  NULL,
    actor_id        VARCHAR(36)  NULL,
    description     VARCHAR(500) NULL,
    created_at      DATETIME(6)  NOT NULL,
    KEY idx_onbe_req (request_id),
    KEY idx_onbe_type (event_type),
    CONSTRAINT fk_onbe_req FOREIGN KEY (request_id) REFERENCES onboarding_requests(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
