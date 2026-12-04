# GYMPRO — Gym Management System

A multi-tenant gym operations platform: staff portal for members, memberships, classes, bookings, attendance, trainers, workout & diet plans, equipment, inventory, payments, and reporting — plus a member self-service portal, subscription billing, and platform administration. Built with React 19, Spring Boot 3.5, and MySQL/TiDB, secured by Firebase Authentication with server-side RBAC and organization/branch isolation.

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
[![Tests](https://img.shields.io/badge/Tests-294%20passing-brightgreen)](#testing)

> Free-tier demo: the backend sleeps after ~15 min idle — the first request may take up to ~60s (cold start).

## Tech Stack

**Frontend** (`frontend/`)
- React 19 + JavaScript/JSX, Vite, Tailwind CSS, React Router
- Firebase JS SDK (Authentication only)
- Vitest + Testing Library

**Backend** (`backend/`)
- Java 25, Spring Boot 3.5.6, Spring Security, Spring Data JPA / Hibernate 6.6
- MySQL Connector/J + HikariCP; Flyway migrations (V1–V11)
- Firebase Admin SDK (ID-token verification)
- Maven; JUnit/Mockito/Spring test suites

**Infrastructure**
- Vercel (frontend hosting), Render (backend Docker), TiDB Cloud (MySQL-compatible DB), Firebase Auth

## Features

- **Multi-tenant** organizations & branches with server-side isolation
- **RBAC**: platform admin, org owner/admin, branch manager, trainer, staff, member
- Members, trainers, membership plans, subscriptions & entitlement gating
- Classes & bookings (capacity + duplicate prevention), attendance check-in/out
- Payments, invoices, expenses, payroll (offline records; Razorpay integration present but dormant)
- Workout & diet plans, PT packages/sessions
- Equipment & inventory with stock-movement audit trail
- Member self-service portal (`/api/me/*`)
- Owner activation keys, member invitations, platform administration
- Dashboard & reports computed from live data

## Project Structure

```
frontend/          React SPA (Vite) — all UI
  src/lib/api.js   API client (Firebase token + tenant headers)
  src/lib/firebase.js  Firebase client init (env-driven)
backend/           Spring Boot REST API
  src/main/java/com/gympro/api/   controllers, services, security, models
  src/main/resources/db/migration/  Flyway V1–V11
  Dockerfile       Render deployment image
docs/              deployment-audit, security, integration, features, qa, release docs
server/            legacy Express code — not deployed, kept for reference
```

## Getting Started

**Prerequisites**: Java 25, Maven, Node 20+, Docker Desktop, a Firebase project.

```bash
# 1. Database (local MySQL 8.4)
cd backend && docker compose up -d

# 2. Backend (:8090) — spring-dotenv loads backend/.env automatically
cp backend/.env.example backend/.env   # fill DB_*, FIREBASE_*
cd backend && mvn spring-boot:run

# 3. Frontend (:5173)
cd frontend && cp .env.example .env     # fill VITE_FIREBASE_* + VITE_API_BASE_URL
npm install && npm run dev
```

## Environment Variables

- **Frontend** (`frontend/.env`, public by design): `VITE_API_BASE_URL`, six `VITE_FIREBASE_*`, optional `VITE_RAZORPAY_KEY_ID`, `VITE_CONTACT_EMAIL`
- **Backend** (`backend/.env`, server-only secrets): `DB_URL`, `DB_USER`, `DB_PASSWORD`, `FIREBASE_PROJECT_ID`, `FIREBASE_SERVICE_ACCOUNT_PATH` or `FIREBASE_SERVICE_ACCOUNT_JSON`, `PLATFORM_ADMIN_EMAILS`, `CORS_ALLOWED_ORIGINS`, `APP_BASE_URL`, optional `MAIL_*`, `RAZORPAY_*`

Full contracts: `frontend/.env.example`, `backend/.env.example`, `docs/deployment/BACKEND_ENVIRONMENT_VARIABLES.md`.

## Testing

```bash
cd backend  && mvn test          # 181 tests — auth, RBAC, tenant isolation, subscriptions, scheduler
cd frontend && npx vitest run    # 113 tests
cd frontend && npm run lint      # 0 errors
cd frontend && npm run build     # production bundle
```

Playwright E2E (29 specs, isolated `gympro_it` stack) — see `docs/qa/PLAYWRIGHT_E2E_REPORT.md` for repro steps.

## Deployment

- **Frontend**: Vercel — auto-deploys `main`; config in `frontend/vercel.json`
- **Backend**: Render — Docker (`backend/Dockerfile`); env vars in Render dashboard; `SPRING_PROFILES_ACTIVE=production` enforces fail-fast config validation
- Runbooks: `docs/release/PRODUCTION_DEPLOYMENT_RUNBOOK.md`, `docs/release/FINAL_PROJECT_HANDOVER.md`
- **Firebase CLI**: `.firebaserc` intentionally has no `default` alias — every command requires explicit project selection, e.g. `firebase deploy --only firestore:rules --project production` (project `gym-management-1d3a8`)

## Security

- Firebase ID tokens verified server-side on every API request; production fails closed if credentials are missing
- Org/branch isolation enforced in `OrgContextService` + scoped repositories — not just hidden in UI
- Rate limiting on sensitive endpoints; restrictive CORS (exact origins); parameterized JPA only
- No secrets in the repo — `.env*`, service-account JSON, keys all gitignored; verified clean git history
- Reports: `docs/security/`, `docs/qa/SECURITY_AUDIT_REPORT.md`

## Known Limitations

- Production subscription plans are empty until seeded via platform admin (owner decision pending)
- Razorpay payments dormant until keys are configured; offline payment recording works today
- SMTP not configured — invitation/expiry emails require `MAIL_*` credentials
- Render free tier: ~1 min cold starts after 15 min idle
- Plan quota limits (members/trainers/branches per subscription tier) not yet implemented
- In-memory rate limiting is per-instance (fine at current scale)

## License

MIT
