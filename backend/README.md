# GymPro Backend

Spring Boot REST API for GymPro — a multi-tenant gym management platform. Java 25, Spring Boot 3.5.6, Spring Data JPA, Flyway, Firebase Admin SDK (auth), Razorpay (payments), MySQL 8.4 / TiDB Cloud.

## Requirements

- Java 25 (Temurin)
- Maven 3.9+
- MySQL 8.4 (local dev via Docker) or TiDB Cloud (production)
- Firebase project with Admin SDK credentials

## Quick start (local)

```bash
# 1. Start local MySQL 8.4 on :3307
docker compose up -d

# 2. Configure environment
cp .env.example .env   # fill DB_*, FIREBASE_*

# 3. Run with the local profile (pins datasource to localhost:3307)
SPRING_PROFILES_ACTIVE=local mvn spring-boot:run
```

The API listens on `http://localhost:8090` (`PORT` env var overrides). Flyway applies `V1`–`V27` automatically on startup. `ddl-auto: validate` — the schema must match the entities exactly; never let Hibernate create/alter tables.

Optional: `APP_PLANS_SEED_ENABLED=true` runs `PlanSeedRunner` once at startup to idempotently seed the official subscription plans.

## Build & test

```bash
mvn test                 # full suite (~460 tests)
mvn -DskipTests package  # produces target/gympro-api-*.jar
```

## Project structure

```
src/main/java/com/gympro/api/
  admin/          org admin: memberships, users, logs, ownership transfer
  attendance/     check-in / check-out / history
  auth/           /api/me — identity, profile, preferences, notification state
  billing/        invoices: create, payments, cancel
  classes/        class CRUD, bookings
  config/         exception handling, datasource safety guard
  dashboard/      org dashboard aggregates
  equipment/      equipment CRUD
  expenses/       expense CRUD, approval, pay/cancel
  finance/        finance summary, P&L, employee directory
  inventory/      products, stock movements
  jobs/           scheduled jobs (membership expiry)
  mail/           SMTP mail service
  memberinvite/   member invitations + member self-service portal
  members/        member CRUD, lifecycle, payments, reconciliation
  migration/      one-shot Firestore→MySQL importer (MIGRATION_IMPORT_DIR)
  model/          JPA entities (no JPA relationships — ID columns + FK constraints in DB)
  notifications/  notification read state
  onboarding/     activation requests, enquiries, platform admin workflows
  org/            organizations & branches
  owner/          owner registration via activation keys
  payments/       payment records + Razorpay gateway
  payroll/        payroll entries, payslips
  plans/          membership plans & templates
  platform/       platform-admin APIs (orgs, plans, keys, metrics)
  pt/             PT packages & sessions
  repository/     Spring Data repositories
  security/       Firebase token filter, rate limiting, SecurityConfig
  settings/       org settings key/value
  subscription/   platform subscription plans, checkout, verify
  trainers/       trainer profiles + trainer self-service
  training/       workout & diet plans
src/main/resources/
  application.yml          base config (env-var driven)
  application-local.yml    local profile — hard-pinned localhost datasource
  db/migration/            Flyway V1–V27
Dockerfile                 multi-stage production image (Render)
docker-compose.yml         local MySQL 8.4 on :3307
```

## API architecture

- All endpoints under `/api/**`. See [`docs/API.md`](../docs/API.md) for the endpoint reference.
- **Auth**: Firebase ID token in `Authorization: Bearer <token>`, verified server-side by `FirebaseTokenFilter`. No sessions, no cookies.
- **Tenant context**: `X-Org-Id` and `X-Branch-Id` headers select the organization/branch; `OrgContextService` enforces membership and branch visibility on every scoped query.
- **Public endpoints** (explicit allowlist in `SecurityConfig`): `GET /api/health`, `GET /api/subscription/plans`, `POST /api/owner/validate-key`, `POST /api/onboarding-requests`, `POST /api/payments/gateway/webhook`, `OPTIONS` preflights. Everything else requires authentication.
- **RBAC**: roles resolved from `organization_memberships` — `org_owner`, `org_admin`, `branch_manager`, `trainer`, `staff`, `member`. Finance endpoints (`/api/finance`, payroll, expenses) require owner/admin via `requireFinance`.
- **Audit**: sensitive mutations write `SystemLog` rows.
- **Errors**: JSON `{"message": ...}`; 401 unauthenticated, 403 forbidden, 409 conflicts (duplicates, invalid state transitions).

## Database & Flyway

- Migrations live in `src/main/resources/db/migration/V<n>__<description>.sql`, currently **V1–V27**.
- **Never edit, rename, reorder, or delete an applied migration** — Flyway validates checksums and production has already applied them.
- New changes = new versioned migration only. Additive, nullable/defaulted columns preferred (TiDB-safe).
- `V24` added the FK constraints; `V25`–`V27` added payment cancellation, invoice billing, and finance fields.
- ER diagram and schema conventions: [`docs/database/DATABASE.md`](../docs/database/DATABASE.md).

## Configuration

All configuration is environment-variable driven — see `.env.example` for the full list. Key groups:

| Group | Variables |
|---|---|
| Datasource | `DB_URL`, `DB_USER`, `DB_PASSWORD` |
| Firebase | `FIREBASE_PROJECT_ID`, `FIREBASE_SERVICE_ACCOUNT_PATH` **or** `FIREBASE_SERVICE_ACCOUNT_JSON` |
| Platform | `PLATFORM_ADMIN_EMAILS`, `APP_BASE_URL`, `APP_INVITE_TOKEN_KEY`, `APP_PLANS_SEED_ENABLED` |
| CORS/mail | `CORS_ALLOWED_ORIGINS`, `MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME`, `MAIL_PASSWORD`, `MAIL_FROM` |
| Payments | `RAZORPAY_KEY_ID`, `RAZORPAY_KEY_SECRET`, `RAZORPAY_WEBHOOK_SECRET` |
| AI | `GEMINI_API_KEY`, `GEMINI_MODEL`, `GEMINI_BASE_URL` |
| Migration | `MIGRATION_IMPORT_DIR` (one-shot importer) |
| Server | `PORT`, `SPRING_PROFILES_ACTIVE` |

**Profiles**: `local` pins the datasource to `localhost:3307` (a production `DB_URL` in `.env` cannot leak into local runs). `production` activates `DatasourceSafetyGuard`, which refuses non-local DB URLs unless the profile is `production`, and enables fail-fast config validation.

## Deployment

- **Render**: `backend/Dockerfile` multi-stage build; set env vars in the Render dashboard; `SPRING_PROFILES_ACTIVE=production`. Health check: `GET /api/health`.
- Flyway runs automatically at startup — migrations apply on deploy.
- See [`docs/deployment/RENDER_DEPLOYMENT.md`](../docs/deployment/RENDER_DEPLOYMENT.md) and [`docs/DEPLOYMENT.md`](../docs/DEPLOYMENT.md).

## Scripts

`scripts/` (repo root): `backup-db.sh`, `restore-db.sh`, `smoke-test.sh`, `export-firestore.mjs`, `backup-firestore.mjs` (legacy Firestore migration tooling).
