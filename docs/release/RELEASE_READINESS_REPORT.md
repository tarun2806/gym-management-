# GymPro — Release Readiness Report (Round 14, updated Round 15)

Date: 2026-12-05 · Branch `main` · Assessment only — no deploys, commits, or production changes. Builds on Round 13 final audit (`docs/audit/FINAL_AUDIT_REPORT.md`, verdict: CONDITIONAL PASS) and Rounds 10–12 production evidence.

> **Round 15 update**: acceptance probing found the production backend **unreachable** (TCP open, HTTP timeout >90s on all paths — see `CONTROLLED_ACCEPTANCE_TEST_RESULTS.md`, defect R15-1). Verdict is superseded by **ACCEPTANCE TESTING BLOCKED** until backend availability is restored and owner approvals/credentials are provided (`OWNER_CONFIGURATION_ACTIONS.md`).

## 1. Verdict: **READY WITH CONDITIONS**

GymPro is ready for **controlled acceptance testing** with a real organization under supervision. It is **not** ready for unattended general availability until the P1 items in §7 are closed.

## 2. Verified production architecture (repository + prior-round evidence)

| Layer | Evidence | Status |
|---|---|---|
| Frontend | React 19/Vite → Vercel (`gympro-taupe.vercel.app`) | Deployed; 39/39 unauth Playwright pass locally |
| Backend | Spring Boot → Render Docker (`gympro-backend-0owr.onrender.com`) | Deployed; `/api/health` DB-aware (Phase 8 fix) |
| Database | TiDB Cloud MySQL, Flyway V1–V11, `ddl-auto=validate`, TLS `VERIFY_IDENTITY` | Prod validator enforces TLS + non-localhost CORS/DB |
| Auth | Firebase Auth (email/password + Google) → Admin SDK `verifyIdToken` w/ project-identity check | Fail-closed; rate-limited auth endpoints |
| Payments | Razorpay order→verify HMAC + webhook raw-body HMAC, idempotent | Code-verified; **dormant until keys configured** |
| Email | SMTP via `EmailService` | **Dormant until MAIL_* configured** |

Request flow: SPA → `api.js` (20s timeout) → `X-Org-Id`/`X-Branch-Id` headers + Firebase ID token → `FirebaseTokenFilter` → `OrgContextService.require*` (active membership + role + branch scope) → controller → repository (org-filtered) → MySQL.

## 3. Environment & configuration readiness

Full contract in `backend/.env.example` / `frontend/.env.example`; production enforcement in `ProductionConfigValidator` (fails fast on missing Firebase creds, non-TLS DB URL, localhost CORS/DB origins when `production` profile active).

| Variable(s) | Component | Required prod? | Startup-blocking? | Sensitive |
|---|---|---|---|---|
| `DB_URL` (TLS), `DB_USER`, `DB_PASSWORD` | Backend | Yes | Yes (context fails) | Yes |
| `FIREBASE_SERVICE_ACCOUNT_JSON` or `_PATH`, `FIREBASE_PROJECT_ID` | Backend | Yes | Yes (validator) | Yes |
| `PLATFORM_ADMIN_EMAILS` | Backend | Yes (bootstraps first platform admin) | No (warns) | No |
| `CORS_ALLOWED_ORIGINS` | Backend | Yes | Yes (validator rejects localhost) | No |
| `APP_BASE_URL` | Backend | Yes (invite links) | No | No |
| `VITE_FIREBASE_*` (6), `VITE_API_BASE_URL` | Frontend | Yes | Build-time | No (public) |
| `VITE_RAZORPAY_KEY_ID` | Frontend | Only if payments enabled | No | Semi (public key id) |
| `RAZORPAY_KEY_ID/SECRET/WEBHOOK_SECRET` | Backend | Only if payments enabled | No (dormant) | Yes |
| `MAIL_HOST/PORT/USERNAME/PASSWORD/FROM` | Backend | Only if email enabled | No (graceful) | Yes |
| `SPRING_PROFILES_ACTIVE=production` | Backend | Yes | — | No |
| `PORT` | Backend | Render injects | No (default 8090) | No |
| `MIGRATION_IMPORT_DIR` | Backend | No (one-shot importer) | No | No |
| `VITE_CONTACT_EMAIL`, `VITE_RAZORPAY_KEY_ID` | Frontend | Optional | No | No |

No dev defaults leak into prod: validator rejects `localhost` CORS/DB under `production` profile.

## 4. Authentication & onboarding readiness

Verified flow (source + unit tests): signup → Firebase email verify → `MeController` → org creation via activation key (`OwnerRegistrationController`, SHA-256 hash, single-use atomic redeem) → owner membership → branch creation → member/staff invites (`MemberInvitationController`, 7-day expiry, rate-limited redeem) → login/logout → suspended org blocks back-office roles.

**Manual operational steps remaining**: generate activation keys (platform admin UI), configure SMTP for invite emails (else copy-link flow), seed subscription plans (platform admin UI), optional Razorpay KYC + keys.

## 5. Role-based acceptance

See `ROLE_BASED_ACCEPTANCE_TEST_PLAN.md` — full matrix for all 7 roles incl. negative tests (cross-org/cross-branch, foreign IDs, privilege escalation, expired/revoked keys). Backend enforcement is source-verified; **execution pending** on controlled environment.

## 6. Core business workflow readiness

| Feature | Status |
|---|---|
| Org onboarding, branches, members, invites, trainers/staff, plans, workouts, diet, PT, attendance, invoices, payments(records), reports, notifications, settings, subscription mgmt, platform admin | Implemented + unit/contract verified; **authenticated runtime verification pending** |
| Member invite emails | Requires SMTP config (copy-link fallback works) |
| Razorpay subscription checkout | Requires keys + KYC; dormant-safe |
| Firestore→MySQL import | Available via `MIGRATION_IMPORT_DIR`, not needed for fresh prod |

## 7. Release blocker register

| ID | Sev | Item | Type | Blocks? |
|---|---|---|---|---|
| R14-1 | P1 | Authenticated acceptance testing never executed (no staging) | Process | Blocks GA; **not** controlled acceptance |
| R14-2 | P1 | Production subscription plans table empty until seeded | Config/business | Blocks paid subscriptions |
| R14-3 | P1 | SMTP unconfigured → invite/expiry emails dormant | Config | Blocks email delivery only |
| R14-4 | P2 | Razorpay keys/webhook secret unset → payments dormant | Config/KYC | Blocks payments only |
| R14-5 | P2 | 7 `@SpringBootTest`s unverified locally (Docker down) | Test infra | No — CI MySQL 8.4 green |
| R14-6 | P2 | Backup/restore never drill-tested on TiDB prod | Ops | Before GA |
| R14-7 | P3 | `firebase@12` vs `rules-unit-testing@6` peer mismatch | Dep | No (dev-only) |
| R14-8 | P3 | Billing `notes` ignored; `$` hardcoded in 2 pages | Cosmetic | No |
| R14-9 | P4 | Authenticated Playwright specs need E2E env + 7 test identities | Test infra | For full E2E only |

**Code defects: none unresolved** (Round 13 closed all P0–P2).

## 8. Database & backup readiness

- Migrations forward-only V1–V11; `ddl-auto=validate` fails deploy on drift (safe).
- Connection pool: Spring defaults (HikariCP); no custom tuning — adequate for launch scale; monitor.
- Backup: `scripts/backup-db.sh`/`restore-db.sh` + `docs/release/DATABASE_BACKUP_AND_RESTORE_RUNBOOK.md` + TiDB PITR docs exist — **restore drill not evidenced** (R14-6).
- Org/branch deletes are FK-guarded (409) — no cascade data loss.

## 9. Operational readiness

Implemented: DB-aware `/api/health`, Render health checks, structured logging (no secrets/tokens logged — verified), rate limiting on auth/redeem endpoints, hourly idempotent membership-expiry scheduler (org timezones), org suspend/reactivate (platform admin), credential-rotation runbook.
Missing/manual: uptime monitoring, alerting, on-call ownership, payment-failure dashboards — **external tools required**.

## 10. Performance

No benchmarks run — **pending**. Known facts: API 20s timeout, paginated lists where implemented, reports fetch bounded pages (attendance now size=500), cold-start ~60s on Render free/starter tier. Safe benchmark plan: k6 smoke (100 VU, 10 min) against staging once available; measure p95 on `/api/members`, `/api/attendance/history`, dashboard aggregates.

## 11. Browser/device acceptance

Existing Playwright coverage: 39 unauthenticated pass locally (routes, marketing, viewports, mobile menu). Authenticated specs (67 total incl. roles/CRUD/journeys) require `E2E_*` env + isolated backend — **not run**. Browser matrix: Chrome/Safari/Firefox/Edge desktop+mobile per `docs/qa/BROWSER_COMPATIBILITY_REPORT.md` (prior round).

## 12. External configuration requirements (owner actions)

1. Seed subscription plans (platform admin).
2. Configure SMTP (or accept copy-link invites).
3. Razorpay: KYC + key pair + webhook secret (optional for launch).
4. Confirm Firebase authorized domains include Vercel domain (console check).
5. TiDB backup schedule verification + first restore drill.
6. `PLATFORM_ADMIN_EMAILS` set on Render.

## 13. Business decisions needed

- Trial length / plan pricing finalization (`OWNER_DECISION_REGISTER.md` has open items).
- Whether payments launch with v1 or post-launch.
- Support channel & SLA ownership.

## 14. Final verdict reasoning

Code, security, data integrity, and CI are verified to a high standard (196 backend + 113 frontend + 165 rules + 39 e2e tests green). The only path to release is **controlled acceptance**: deploy is already live; run the role-based acceptance plan (§`ROLE_BASED_ACCEPTANCE_TEST_PLAN.md`) with the first real organization, keep payments/email dormant or configure them, execute one backup restore drill, then declare GA.

**READY WITH CONDITIONS** — conditions: R14-1 through R14-4 above.
