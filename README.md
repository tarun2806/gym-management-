# GYMPRO — Gym Management System

A multi-tenant gym operations platform: a public marketing site, staff portal for members, memberships, classes, bookings, attendance, trainers, workout & diet plans, equipment, inventory, payments, and reporting — plus a member self-service portal, subscription billing (monthly & annual via Razorpay), onboarding/activation workflow, notifications, and platform administration. Built with React 19, Spring Boot 3.5, and MySQL/TiDB, secured by Firebase Authentication with server-side RBAC and organization/branch isolation.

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
[![Tests](https://img.shields.io/badge/Tests-440%2B%20passing-brightgreen)](#testing)

> Free-tier demo: the backend sleeps after ~15 min idle — the first request may take up to ~60s (cold start).

## Tech Stack

**Frontend** (`frontend/`)
- React 19 + JavaScript/JSX, Vite, Tailwind CSS, React Router
- Firebase JS SDK (Authentication only)
- Public marketing site (home, features, live pricing, how-it-works, solutions, about, contact)
- Vitest + Testing Library, Playwright E2E

**Backend** (`backend/`)
- Java 25, Spring Boot 3.5.6, Spring Security, Spring Data JPA / Hibernate 6.6
- MySQL Connector/J + HikariCP; Flyway migrations (V1–V14)
- Firebase Admin SDK (ID-token verification)
- Razorpay SDK (subscription checkout + member-payment gateway)
- Maven; JUnit/Mockito/Spring test suites

**Infrastructure**
- Vercel (frontend hosting), Render (backend Docker), MySQL/TiDB (database), Firebase Auth

## Features

- **Marketing site** with a live pricing page served from `GET /api/subscription/plans` (public, no auth)
- **Platform subscription plans** — Starter ₹999/mo · ₹9,990/yr, Professional ₹1,999/mo · ₹19,990/yr, Enterprise ₹3,999/mo · ₹39,990/yr (INR, monthly & annual billing)
- **Subscription billing** — Razorpay order creation with server-side amounts, HMAC signature verification, idempotent activation/extension
- **Onboarding workflow** — vendor-issued owner activation keys, member invitations, public activation requests & contact enquiries reviewed by platform admins
- **Platform administration** — dashboard, organizations, plans, activation keys/requests, enquiries
- **Multi-tenant** organizations & branches with server-side isolation
- **RBAC**: platform admin, org owner/admin, branch manager, trainer, staff, member
- Members, trainers, membership plans, subscriptions & entitlement gating
- Classes & bookings (capacity + duplicate prevention), attendance check-in/out
- Payments, invoices, expenses, payroll; Razorpay gateway for member payments and subscriptions
- Workout & diet plans, PT packages/sessions
- Equipment & inventory with stock-movement audit trail
- Member self-service portal (`/api/me/*`)
- Notifications & user preferences, membership-expiry scheduler
- Dashboard & reports computed from live data

## Project Structure

```
frontend/          React SPA (Vite) — marketing site + all app UI
  src/pages/marketing/   public pages (Home, Pricing, Contact, …)
  src/pages/platform/    platform-admin console
  src/lib/api.js   API client (Firebase token + tenant headers)
  src/lib/firebase.js  Firebase client init (env-driven)
backend/           Spring Boot REST API
  src/main/java/com/gympro/api/   controllers, services, security, models
    subscription/   plan catalog, checkout/verify, PlanSeedRunner
    onboarding/     activation requests, enquiries, admin services
    platform/       platform-admin APIs
  src/main/resources/db/migration/  Flyway V1–V14
  Dockerfile       Render deployment image
docs/              deployment, security, integration, features, qa, release, audit, product docs
```

## Access & Onboarding

GymPro is a multi-organization gym management platform designed to help gym owners manage members, trainers, memberships, attendance, payments, and daily operations.

### Accessing GymPro

GymPro currently uses an **invitation-based onboarding system** managed by the Platform Administrator. If you are interested in:

- Testing GymPro for your gym
- Using GymPro to manage your fitness center
- Exploring the platform as a gym owner
- Getting access for your trainers or members

Please contact us through the **Contact Us** page on our website. Our Platform Administrator will review your request and provide an appropriate invitation link.

> **Important:** GymPro is invitation-based. Public registration does not automatically grant access to an organization or its management features — users cannot independently create an organization and start using the platform without approval.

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

Interested in trying GymPro? Contact us through the website's Contact Us page to request an invitation. Please include:

- Your name
- Email address
- Gym or organization name
- Whether you want a demo or to use GymPro for your gym

Invitation approval and access are managed by the GymPro Platform Administrator.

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
- **Backend** (`backend/.env`, server-only secrets): `DB_URL`, `DB_USER`, `DB_PASSWORD`, `FIREBASE_PROJECT_ID`, `FIREBASE_SERVICE_ACCOUNT_PATH` or `FIREBASE_SERVICE_ACCOUNT_JSON`, `PLATFORM_ADMIN_EMAILS`, `CORS_ALLOWED_ORIGINS`, `APP_BASE_URL`, optional `MAIL_*`, `RAZORPAY_*`, `APP_PLANS_SEED_ENABLED`

Full contracts: `frontend/.env.example`, `backend/.env.example`, `docs/deployment/BACKEND_ENVIRONMENT_VARIABLES.md`.

## Testing

```bash
cd backend  && mvn test          # ~287 tests — auth, RBAC, tenant isolation, subscriptions, onboarding
cd frontend && npx vitest run    # 155 tests
cd frontend && npm run lint      # 0 errors
cd frontend && npm run build     # production bundle
```

Playwright E2E (29 specs, isolated `gympro_it` stack) — see `docs/qa/PLAYWRIGHT_E2E_REPORT.md` for repro steps.

## Deployment

- **Frontend**: Vercel — auto-deploys `main`; config in `frontend/vercel.json`
- **Backend**: Render — Docker (`backend/Dockerfile`); env vars in Render dashboard; `SPRING_PROFILES_ACTIVE=production` enforces fail-fast config validation
- **Plan seeding in production is a deliberate, owner-approved step** (`APP_PLANS_SEED_ENABLED=true` on one controlled restart) — see `docs/release/PRODUCTION_FLYWAY_V12_RECOVERY_REPORT.md`
- Runbooks: `docs/release/PRODUCTION_DEPLOYMENT_RUNBOOK.md`, `docs/release/FINAL_PROJECT_HANDOVER.md`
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

## Known Limitations

- Plan feature/limit metadata (branches, members, staff per tier) is stored on plans but **not yet enforced** — see `docs/product/PLATFORM_PRICING_AND_ENTITLEMENTS.md`
- Razorpay requires `RAZORPAY_KEY_ID`/`RAZORPAY_KEY_SECRET` to be configured per environment; offline payment recording works regardless
- SMTP not configured — invitation/expiry emails require `MAIL_*` credentials
- Render free tier: ~1 min cold starts after 15 min idle
- In-memory rate limiting is per-instance (fine at current scale)

## License

MIT
