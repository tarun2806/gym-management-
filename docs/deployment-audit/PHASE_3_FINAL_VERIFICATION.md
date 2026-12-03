# Phase 3 — Final Pre-Deployment Verification

Baseline: `main` @ `ee9d557` + uncommitted Phase-2 changes (Dockerfile, vercel.json, SA-JSON env, CI cleanup, validator hardening). Verified 2026-12-03 by source inspection + executed builds/tests. No code changed during this phase except one Dockerfile HEALTHCHECK defect fix (documented below).

## Verification matrix

| # | Check | Result | Evidence |
|---|---|---|---|
| 1 | Java 25 + hosting compatibility | **PASS** | `pom.xml` `java.version=25`; image `maven:3.9-eclipse-temurin-25` → `eclipse-temurin:25-jre`; container `java -version` = Temurin 25.0.5.1 |
| 2 | Backend image startup / Render PORT | **PASS** | `server.port=${PORT:8090}` (`application.yml:31`); Render injects `PORT`; `EXPOSE 8080` documented |
| 3 | Docker HEALTHCHECK | **FAIL → FIXED** | Original used `wget` — **absent** in JRE image (verified: no wget/curl, bash present). Replaced with bash `/dev/tcp` TCP check; image rebuilt OK. Render's own HTTP check uses `/api/health` regardless |
| 4 | Firebase inline JSON credential parsing | **PASS** | `FirebaseAuthProvider.resolveCredentials()` — `service-account-json` env → `ByteArrayInputStream` → `GoogleCredentials.fromStream`; order JSON→path→ADC; blank-safe |
| 5 | SA permissions / secret handling | **PASS** | JSON supplied via env var (Render secret), never in repo/image; `.gitignore` covers `*.service-account.json`; no logging of credential material |
| 6 | Production MySQL TLS verification | **PASS** | `ProductionConfigValidator` rejects `useSSL=false`/`requireSSL=false`/`verifyServerCertificate=false` in `DB_URL` under `production` profile; prod `DB_URL` must carry verified-TLS params (provider CA or `verifyServerCertificate=true`) |
| 7 | Connection pool / memory | **PASS (tuned)** | HikariCP default max 10 — adequate single instance; `JAVA_TOOL_OPTIONS=-XX:MaxRAMPercentage=75.0` caps heap ~384 MB on 512 MB instances; non-root user; `open-in-view=false` |
| 8 | Vercel SPA routing + headers | **PASS** | `frontend/vercel.json`: Vite preset, `dist`, rewrite `/*→/index.html`, nosniff/DENY/Referrer-Policy headers |
| 9 | Frontend API URL config | **PASS** | `VITE_API_BASE_URL` build-time; prod has no localhost fallback (`import.meta.env.DEV` gate in `api.js`, `Home.jsx`, `Pricing.jsx`) |
| 10 | CORS for production | **PASS** | `CORS_ALLOWED_ORIGINS` env-driven allowlist; validator rejects localhost origins under `production` profile; credentials disabled |
| 11 | GitHub Actions CI | **PASS** | `ci.yml` = `backend` (Maven + MySQL 8.4 svc on `gympro_it`) + `validate` (lint/vitest/audit/rules/build); obsolete Firebase Hosting deploy jobs removed; YAML valid; no auto-deploy remains |
| 12 | AuthN/AuthZ | **PASS** | 99/99 Maven incl. PublicApiSecurityTest, ControllerBranchIsolationTest, AdminRoleEscalationTest; memberships from MySQL per request; fail-closed Firebase verify |
| 13 | Admin init / provisioning | **PASS** | `PLATFORM_ADMIN_EMAILS` bootstrap in `FirebaseTokenFilter.promotePlatformAdminIfListed`; owner onboarding via activation keys (`OwnerRegistrationController`, SHA-256 hashed, rate-limited) |
| 14 | Email / SMTP prod requirements | **WARNING** | `MAIL_*` env-driven; optional — app runs without, invite emails silently unavailable. Prod needs real SMTP creds (Gmail app password or provider) + `APP_BASE_URL`/`MAIL_FROM` set to public URLs |
| 15 | DB migration / backup strategy | **PASS** | Flyway V1–V8 auto-applied on boot, `ddl-auto=validate`; applied on both `gympro`+`gympro_it`; `scripts/backup-db.sh`/`restore-db.sh` exist; provider daily backups + off-site dumps recommended |
| 16 | E2E isolation | **PASS** | helpers refuse `:8090`/non-`gympro_it`; 67/67 Playwright on isolated stack |
| 17 | Secrets in repo | **PASS** | scan clean; service-account JSON gitignored; `.env.example` placeholders only |
| 18 | Firestore rules tests | **PASS** | 81/81 on isolated emulator port |

## Executed verification (this phase)
- `docker build backend/` → **PASS** (twice; post-fix rebuild clean)
- `docker run --entrypoint` probes → Java 25.0.5.1, heap env applied, **wget/curl absent** (defect found & fixed)
- `mvn test` → **99/99** · `vitest` → **113/113** · `vite build` → PASS · `eslint` → 0 errors

## Verdict: **GO — conditional**

All code-side blockers resolved. GO for deployment **once** the manual steps in `PRODUCTION_DEPLOYMENT_CHECKLIST.md` Phase 1–3 are done: create Vercel/Render/MySQL accounts, set env vars (incl. `FIREBASE_SERVICE_ACCOUNT_JSON`, TLS `DB_URL`, real `CORS_ALLOWED_ORIGINS`, `PLATFORM_ADMIN_EMAILS`), provision an **empty demo schema**, and smoke-test. Remaining WARNINGs are operational (SMTP creds, cold starts on free tiers, 1-day backups on free DB) — acceptable for a demo launch, not for real member data.
