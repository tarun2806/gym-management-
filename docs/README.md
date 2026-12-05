# GymPro Documentation Index

Root [`README.md`](../README.md) is the entry point — overview, stack, setup, testing, deployment.

## Start here
- [Architecture](architecture/ARCHITECTURE.md) — request flow, identity model, RBAC matrix
- [Deployment](deployment/RENDER_DEPLOYMENT.md) · [Vercel](deployment/VERCEL_DEPLOYMENT.md) — current deploy guides
- [Environment variables](deployment/BACKEND_ENVIRONMENT_VARIABLES.md) · [Frontend](deployment/FRONTEND_ENVIRONMENT_VARIABLES.md)

## Operations & security
- [Release readiness report](release/RELEASE_READINESS_REPORT.md) — Round 14 verdict + blocker register
- [Role-based acceptance test plan](release/ROLE_BASED_ACCEPTANCE_TEST_PLAN.md) — 7-role matrix + negative tests
- [Production deployment checklist](release/PRODUCTION_DEPLOYMENT_CHECKLIST.md) — go/no-go gates
- [Controlled acceptance results](release/CONTROLLED_ACCEPTANCE_TEST_RESULTS.md) — Round 15 verdict: BLOCKED (backend unreachable)
- [Owner configuration actions](release/OWNER_CONFIGURATION_ACTIONS.md) — required env/config steps
- [Acceptance evidence register](release/ACCEPTANCE_EVIDENCE_REGISTER.md) — executed vs blocked tests
- [Production deployment runbook](release/PRODUCTION_DEPLOYMENT_RUNBOOK.md)
- [Rollback & recovery](release/ROLLBACK_AND_RECOVERY_PLAN.md)
- [DB backup/restore runbook](release/DATABASE_BACKUP_AND_RESTORE_RUNBOOK.md)
- [TiDB disaster recovery](operations/TIDB_DISASTER_RECOVERY_RUNBOOK.md)
- [Credential rotation](security/CREDENTIAL_ROTATION_CHECKLIST.md)
- [SMTP setup](operations/SMTP_SETUP_AND_VERIFICATION.md)

## Feature & integration references
- [API integration matrix](integration/API_INTEGRATION_MATRIX.md)
- [Role & permission verification](integration/ROLE_PERMISSION_VERIFICATION.md)
- [Feature completion matrix](features/FEATURE_COMPLETION_MATRIX.md)
- [Workflow docs](features/) — members, payments, subscriptions, notifications, gym ops

## Audit evidence — Round 13 (current, authoritative)

Organized by subject; filenames are descriptive (phase/round numbers preserved inside each report as historical metadata).

- **Inventory & coverage**: [Source inventory & coverage tracker](audit/SOURCE_INVENTORY_AND_COVERAGE.md)
- **Architecture**: [Architecture review](audit/ARCHITECTURE_REVIEW.md) · [system architecture](architecture/ARCHITECTURE.md)
- **Security & RBAC**: [RBAC & security audit](audit/RBAC_AND_SECURITY_AUDIT.md) · [role-permission matrix](security/ROLE_PERMISSION_MATRIX.md) · [defect register](audit/DEFECT_REGISTER.md)
- **Database & data integrity**: [database & feature integrity audit](audit/DATABASE_AND_FEATURE_INTEGRITY_AUDIT.md)
- **Frontend**: [frontend audit](audit/FRONTEND_AUDIT.md)
- **API integration**: [API integration audit](audit/API_INTEGRATION_AUDIT.md) · [API matrix](integration/API_INTEGRATION_MATRIX.md)
- **Infrastructure & CI/CD**: [CI/CD, infrastructure & reliability audit](audit/CICD_INFRASTRUCTURE_AND_RELIABILITY_AUDIT.md)
- **Deep source inspection**: [deep source inspection audit](audit/DEEP_SOURCE_INSPECTION_AUDIT.md)
- **Documentation**: [documentation audit](audit/DOCUMENTATION_AUDIT.md)
- **Final sign-off**: [final audit report](audit/FINAL_AUDIT_REPORT.md)

## Audit evidence — earlier rounds (historical)

- [Complete project audit](audit/COMPLETE_PROJECT_AUDIT.md) — Rounds 1–2 remediation
- [Release verification](audit/RELEASE_VERIFICATION.md) · [production release readiness](audit/PRODUCTION_RELEASE_READINESS.md) — release readiness
- [Firestore data reconciliation](audit/FIRESTORE_DATA_RECONCILIATION.md) · [collection inventory](audit/FIRESTORE_COLLECTION_INVENTORY.md) · [schema gap analysis](audit/SCHEMA_GAP_ANALYSIS.md) · [remediation implementation](audit/REMEDIATION_IMPLEMENTATION_REPORT.md) · [product & frontend repair](audit/PRODUCT_AND_FRONTEND_REPAIR.md) — data migration round
- [Data recovery & onboarding](audit/DATA_RECOVERY_AND_ONBOARDING.md) · [production security closure](audit/PRODUCTION_SECURITY_CLOSURE.md) — operations round
- [Firestore rules migration](audit/FIRESTORE_RULES_MIGRATION.md) · [post-deployment verification](audit/POST_DEPLOYMENT_VERIFICATION.md) — rules round (live rules byte-identical)
- [Pre-commit review](audit/PRE_COMMIT_REVIEW.md) · [production acceptance testing](audit/PRODUCTION_ACCEPTANCE_TESTING.md) · [staging & authenticated E2E](audit/STAGING_AND_AUTHENTICATED_E2E.md) · [audit baseline](audit/AUDIT_BASELINE.md) · [complete codebase audit](audit/COMPLETE_CODEBASE_AUDIT.md) — baseline round

## Historical phase reports (superseded but retained as evidence)
`docs/deployment-audit/` (deployment planning), `docs/features/` implementation report, `docs/integration/` test report, `docs/operations/`, `docs/qa/` QA reports, `docs/release/` release reports, `docs/security/` security audit + remediation.

> Note: recommendations in historical docs to "delete `server/`" are already satisfied — that directory no longer exists.
