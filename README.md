# GymPro — Gym Management System

A multi-tenant gym operations platform: public marketing site, staff/owner portal for members, memberships, classes, bookings, attendance, trainers, workout & diet plans, equipment, inventory, payments, invoicing, and a full finance module (dashboard, P&L, payroll, expenses) — plus a member self-service portal, subscription billing (monthly & annual via Razorpay), onboarding/activation workflow, notifications, and platform administration. Built with React 19, Spring Boot 3.5, and MySQL/TiDB, secured by Firebase Authentication with server-side RBAC and organization/branch isolation.

## Live Demo

| | |
|---|---|
| **🌐 Live Website** | **[gympro-taupe-ten.vercel.app](https://gympro-taupe-ten.vercel.app/)** |
| **⚙️ Backend API** | [gympro-backend-0owr.onrender.com](https://gympro-backend-0owr.onrender.com) |
| **❤️ Health Check** | [gympro-backend-0owr.onrender.com/api/health](https://gympro-backend-0owr.onrender.com/api/health) |

[![Frontend](https://img.shields.io/badge/Frontend-Vercel-black?logo=vercel)](https://gympro-taupe-ten.vercel.app/)
[![Backend](https://img.shields.io/badge/Backend-Render-46E3B7?logo=render)](https://gympro-backend-0owr.onrender.com)
[![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.5-6DB33F?logo=springboot)](backend/pom.xml)
[![React](https://img.shields.io/badge/React-19-61DAFB?logo=react)](frontend/package.json)
[![Java](https://img.shields.io/badge/Java-25-ED8B00?logo=openjdk)](backend/pom.xml)

> Free-tier demo: the backend sleeps after ~15 min idle — the first request may take up to ~60s (cold start).

## Tech Stack

**Frontend** (`frontend/`) — see [`frontend/README.md`](frontend/README.md)
- React 19 + JavaScript/JSX, Vite 7, Tailwind CSS 3, React Router 7
- Firebase JS SDK (Authentication only)
- Vitest + Testing Library, Playwright E2E

**Backend** (`backend/`) — see [`backend/README.md`](backend/README.md)
- Java 25, Spring Boot 3.5.6, Spring Security, Spring Data JPA / Hibernate 6.6
- MySQL Connector/J + HikariCP; Flyway migrations **V1–V27**
- Firebase Admin SDK (ID-token verification)
- Razorpay SDK (subscription checkout + member-payment gateway)
- Google Gemini API (AI diet plans, server-side key only)
- Maven; JUnit/Mockito/Spring test suites (~460 tests)

**Infrastructure**
- Vercel (frontend hosting), Render (backend Docker), TiDB Cloud (database), Firebase Auth

## Features

- **Marketing site** with a live pricing page served from `GET /api/subscription/plans` (public, no auth)
- **Platform subscription plans** — Starter ₹999/mo · ₹9,990/yr, Professional ₹1,999/mo · ₹19,990/yr, Enterprise ₹3,999/mo · ₹39,990/yr (INR, monthly & annual billing)
- **Subscription billing** — Razorpay order creation with server-side amounts, HMAC signature verification, idempotent activation/extension
- **Onboarding workflow** — vendor-issued owner activation keys, member invitations, public activation requests & contact enquiries reviewed by platform admins
- **Platform administration** — dashboard, organizations, plans, activation keys/requests, enquiries
- **Multi-tenant** organizations & branches with server-side isolation (`X-Org-Id`/`X-Branch-Id` + `OrgContextService`)
- **RBAC**: platform admin, org owner/admin, branch manager, trainer, staff, member
- Members, trainers, membership plans, subscriptions & entitlement gating
- Classes & bookings (capacity + duplicate prevention), attendance check-in/out
- **Payments** — pending verification, duplicate-pending prevention, safe cancellation with mandatory reason + audit (V25); Razorpay gateway for member payments and subscriptions
- **Billing** — invoices with server-computed totals, partial payments against outstanding balance, derived status lifecycle (V26)
- **Finance** — cash-basis dashboard: revenue/expense/net-profit summary, P&L by source & category, branch breakdown, monthly trend (V27)
- **Payroll** — employee-validated entries, full earnings structure (basic/commission/bonus/allowances/overtime − deductions − advances), draft→processed→paid workflow, payslips, period uniqueness (V27)
- **Expenses** — approval workflow separate from payment status, pay/cancel with audit, filters, recurring flags (V27)
- Workout & diet plans (incl. AI generation), PT packages/sessions
- Equipment & inventory with stock-movement audit trail
- Member self-service portal (`/api/me/*`)
- Notifications & user preferences, membership-expiry scheduler

## Project Structure

```
frontend/          React SPA (Vite) — marketing site + all app UI
  src/pages/marketing/   public pages (Home, Pricing, Contact, …)
  src/pages/platform/    platform-admin console
  src/pages/payments/    Payments, Billing, Finance, Payroll, Expenses
  src/lib/api.js   API client (Firebase token + tenant headers)
  src/lib/firebase.js  Firebase client init (env-driven)
backend/           Spring Boot REST API
  src/main/java/com/gympro/api/   controllers, services, security, models
    subscription/   plan catalog, checkout/verify, PlanSeedRunner
    onboarding/     activation requests, enquiries, admin services
    platform/       platform-admin APIs
    finance/        finance summary, P&L, employee directory
    billing/        invoices    payroll/   payroll & payslips
    expenses/       expenses    payments/  payments & Razorpay gateway
  src/main/resources/db/migration/  Flyway V1–V27
  Dockerfile       Render deployment image
  docker-compose.yml  local MySQL 8.4 (:3307)
docs/              documentation — see docs/README.md index
scripts/           DB backup/restore, smoke test, Firestore migration tools
docs/database/     database architecture + ER diagram (DATABASE.md)
docs/API.md        API endpoint reference
docs/DEPLOYMENT.md deployment, security & operations guide
```

## Access & Onboarding

GymPro is a multi-organization gym management platform designed to help gym owners manage members, trainers, memberships, attendance, payments, and daily operations.

### Accessing GymPro

GymPro currently uses an **invitation-based onboarding system** managed by the Platform Administrator. If you are interested in testing GymPro, using it for your gym, or getting access for your trainers or members, contact us through the **Contact Us** page — the Platform Administrator reviews requests and issues an invitation or activation key.

> **Important:** GymPro is invitation-based. Public registration does not automatically grant access to an organization — users cannot independently create an organization and start using the platform without approval.

### How to Get Started

1. **Contact Us** — submit a request explaining whether you want a demo or to use GymPro for your gym.
2. **Receive an Invitation** — the Platform Administrator reviews your request and issues an invitation or activation key.
3. **Register Your Account** — open the invitation link and complete registration.
4. **Set Up Your Organization** — if approved for gym ownership, access your organization workspace and configure your gym.
5. **Invite Your Team** — invite trainers, staff, and members through the appropriate invitation workflows.
6. **Start Managing Your Gym** — manage memberships, attendance, payments, trainers, reports, and other gym operations.

### Platform Roles

| Role | Access |
|---|---|
| Platform Administrator | Manages organizations, platform access, and onboarding |
| Gym Owner | Manages their gym, staff, memberships, and operations |
| Gym Admin | Manages permitted gym operations |
| Branch Manager | Manages assigned branch operations |
| Trainer | Accesses trainer-specific features and assigned clients |
| Member | Accesses their membership and member portal |

Access is controlled by role-based permissions and organization-level isolation.

### Request an Invitation

Interested in trying GymPro? Contact us through the website's Contact Us page to request an invitation. Please include your name, email address, gym or organization name, and whether you want a demo or to use GymPro for your gym.

## Getting Started

**Prerequisites**: Java 25, Maven, Node 20+, Docker Desktop, a Firebase project.

```bash
# 1. Database (local MySQL 8.4 on :3307)
cd backend && docker compose up -d

# 2. Backend (:8090)
#    Local profile pins the datasource to localhost:3307 — a production
#    DB_URL in backend/.env can never leak into local runs.
cp backend/.env.example backend/.env   # fill DB_*, FIREBASE_*
cd backend && SPRING_PROFILES_ACTIVE=local APP_PLANS_SEED_ENABLED=true mvn spring-boot:run

# 3. Frontend (:5173)
cd frontend && cp .env.example .env     # fill VITE_FIREBASE_* + VITE_API_BASE_URL
npm install && npm run dev
```

`APP_PLANS_SEED_ENABLED=true` runs `PlanSeedRunner` once at startup — it idempotently creates/updates the three official plans by stable `code` and preserves admin status changes. Details: `docs/product/PLATFORM_PRICING_AND_ENTITLEMENTS.md`.

## Environment Variables

- **Frontend** (`frontend/.env`, public by design): `VITE_API_BASE_URL`, six `VITE_FIREBASE_*`, optional `VITE_RAZORPAY_KEY_ID`, `VITE_CONTACT_EMAIL`
- **Backend** (`backend/.env`, server-only secrets): `DB_URL`, `DB_USER`, `DB_PASSWORD`, `FIREBASE_PROJECT_ID`, `FIREBASE_SERVICE_ACCOUNT_PATH` or `FIREBASE_SERVICE_ACCOUNT_JSON`, `PLATFORM_ADMIN_EMAILS`, `CORS_ALLOWED_ORIGINS`, `APP_BASE_URL`, `APP_INVITE_TOKEN_KEY`, optional `MAIL_*`, `RAZORPAY_*`, `GEMINI_API_KEY`, `GEMINI_MODEL`, `APP_PLANS_SEED_ENABLED`, `MIGRATION_IMPORT_DIR`, `SPRING_PROFILES_ACTIVE`, `PORT`

Full contracts: `frontend/.env.example`, `backend/.env.example`, `docs/deployment/BACKEND_ENVIRONMENT_VARIABLES.md`, `docs/deployment/FRONTEND_ENVIRONMENT_VARIABLES.md`.

## Testing

```bash
cd backend  && mvn test          # ~460 tests — auth, RBAC, tenant isolation, finance, billing
cd frontend && npm test          # ~350 Vitest tests
cd frontend && npm run lint      # 0 errors
cd frontend && npm run build     # production bundle
```

Playwright E2E (specs in `frontend/e2e/`, isolated `gympro_it` stack) — see `docs/qa/PLAYWRIGHT_E2E_REPORT.md` for repro steps.

## Deployment

- **Frontend**: Vercel — auto-deploys `main`; config in `frontend/vercel.json`
- **Backend**: Render — Docker (`backend/Dockerfile`); env vars in Render dashboard; `SPRING_PROFILES_ACTIVE=production` enforces fail-fast config validation; Flyway applies pending migrations on startup
- **Database**: TiDB Cloud — backups via `scripts/backup-db.sh` + provider PITR
- **Plan seeding in production is a deliberate, owner-approved step** (`APP_PLANS_SEED_ENABLED=true` on one controlled restart)
- **Docs**: [`docs/DEPLOYMENT.md`](docs/DEPLOYMENT.md) (deployment, security & operations), [`docs/database/DATABASE.md`](docs/database/DATABASE.md) (schema + ER diagram), [`docs/API.md`](docs/API.md) (endpoint reference)
- Runbooks: `docs/release/PRODUCTION_DEPLOYMENT_RUNBOOK.md`, `docs/release/ROLLBACK_AND_RECOVERY_PLAN.md`
- **Firebase CLI**: `.firebaserc` intentionally has no `default` alias — every command requires explicit project selection, e.g. `firebase deploy --only firestore:rules --project production` (project `gym-management-1d3a8`)

## Security

- Firebase ID tokens verified server-side on every API request; production fails closed if credentials are missing
- Org/branch isolation enforced in `OrgContextService` + scoped repositories — not just hidden in UI
- Public endpoints are an explicit allowlist in `SecurityConfig` (health, plan catalog, key validation, onboarding intake, webhooks)
- Rate limiting on sensitive endpoints; restrictive CORS (exact origins); parameterized JPA only
- Payment amounts and intervals are resolved server-side from plan records — never trusted from request bodies; Razorpay HMAC signature verification before activation
- Local datasource is pinned by `application-local.yml` + `DatasourceSafetyGuard`, which rejects non-local DB URLs outside the production profile
- No secrets in the repo — `.env*`, service-account JSON, keys all gitignored; verified clean git history
- Reports: `docs/security/`, `docs/qa/SECURITY_AUDIT_REPORT.md`

## Financial Rules (business logic)

1. A pending payment is not collected revenue.
2. A membership payment activates a membership only after successful verification.
3. Cancelled payments must never activate memberships.
4. Completed payments cannot be cancelled through the pending-payment cancellation workflow.
5. Invoice payments and membership payments are never counted twice.
6. Paying an ordinary invoice does not activate a membership.
7. Payroll is counted as staff cost in the P&L — it is not duplicated as an expense.
8. Finance reporting is cash-basis: revenue on completed payments, expenses on paid date, payroll on `status=paid`.

## Known Limitations

- Plan feature/limit metadata (branches, members, staff per tier) is stored on plans but **not yet enforced** — see `docs/product/PLATFORM_PRICING_AND_ENTITLEMENTS.md`
- No refund/reversal workflow for completed payments (cancel is pending-only by design)
- Recurring expenses can be configured but no scheduler auto-generates them yet
- Finance aggregation loads org-scoped rows and aggregates in memory — fine at current scale; move to SQL `GROUP BY` if volume grows
- Razorpay requires `RAZORPAY_KEY_ID`/`RAZORPAY_KEY_SECRET` per environment; offline payment recording works regardless
- SMTP not configured — invitation/expiry emails require `MAIL_*` credentials; `GEMINI_API_KEY` unset disables AI diet generation
- Render free tier: ~1 min cold starts after 15 min idle
- In-memory rate limiting is per-instance (fine at current scale)

## Documentation

See [`docs/README.md`](docs/README.md) for the full index — architecture, API reference, database design, deployment runbooks, security audits, and historical release/audit reports.

## License

MIT
