# GymPro — Deployment Readiness Report

Baseline: `main` @ `ee9d557` (pushed to `origin/main`). Audit date: 2026-12-03.

## Stack verified from source

| Layer | Actual implementation |
|---|---|
| Frontend | React 19 + JavaScript (no TypeScript) + Vite 7 — `frontend/` |
| Backend | Java 25 + Spring Boot 3.5.6 + Maven — `backend/` |
| Database | MySQL 8.4, Flyway V1–V8 — `backend/src/main/resources/db/migration/` |
| Auth | Firebase Auth (client) + Firebase Admin SDK token verification (server) |
| Payments | Razorpay — implemented, **dormant** (no keys configured) |
| Email | SMTP via `spring-boot-starter-mail` (`EmailService`) |
| SMS/OTP | **NOT IMPLEMENTED** |
| Analytics/CAPTCHA | **NOT IMPLEMENTED** |
| Cloud storage | **NOT IMPLEMENTED** (no file uploads; images are remote Unsplash URLs in marketing pages) |

## Readiness by area

| Area | Status | Evidence / gap |
|---|---|---|
| Backend Dockerfile | READY | `backend/Dockerfile` — multi-stage Maven→JRE25, non-root, heap-tuned, HEALTHCHECK |
| Frontend Dockerfile | NOT NEEDED | Vercel builds Vite natively |
| `vercel.json` | READY | `frontend/vercel.json` — Vite preset, SPA rewrite, security headers |
| `render.yaml` | Optional | Blueprint for reproducible Render deploy |
| Health endpoint | READY | `GET /api/health` public — `SecurityConfig.java:38`, `MeController.java:34` |
| Port binding | READY | `server.port=${PORT:8090}` — `application.yml:31` |
| DB config | READY | `DB_URL`/`DB_USER`/`DB_PASSWORD` env-driven; Flyway auto-migrates on boot |
| Firebase Admin credentials | READY | `firebase.service-account-json` env added (`FirebaseAuthProvider.resolveCredentials`, `application.yml`); path→JSON→ADC order | |
| MySQL TLS | READY | Prod `DB_URL` carries TLS params; `ProductionConfigValidator` now rejects `useSSL=false`/`requireSSL=false`/`verifyServerCertificate=false` under `production` profile |
| CORS | READY | `CORS_ALLOWED_ORIGINS` env-driven (`application.yml:43`) |
| Production profile guard | READY | `ProductionConfigValidator` fails fast on localhost/missing config under `production` profile |
| Rate limiting | READY | In-memory `RateLimitFilter` on auth-adjacent endpoints — correct for single instance |
| Session/state | READY | Stateless JWT; no server sessions, websockets, or local file storage → horizontally scalable |
| Scheduled job | NOTE | `MembershipExpiryScheduler` runs per-instance; idempotent, but needs ShedLock when scaling >1 instance |
| Memory (512 MB tier) | TIGHT | Needs `-Xmx~384m` tuning in Dockerfile/`JAVA_TOOL_OPTIONS` |
| Logging | READY | stdout via SLF4J → platform log streams |
| Error tracking | NOT IMPLEMENTED | No Sentry/equivalent |
| CI/CD | READY | `ci.yml` = `backend` (Maven+MySQL svc) + `validate` (lint/vitest/audit/rules/build); obsolete Firebase Hosting deploy jobs removed — deploys via Vercel/Render Git integration |

## Verified test state (this baseline)

Maven 99/99 · Vitest 113/113 · ESLint 0 errors · `vite build` PASS · Playwright 67/67 (isolated `gympro_it`) · Firestore rules 81/81.

## Overall readiness: ~90%

Solid application code and security posture; blocked from production solely by missing deploy artifacts (Dockerfile, vercel.json, inline-SA support, TLS DB URL) and uncreated accounts — no architectural defects.
