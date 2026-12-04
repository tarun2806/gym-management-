# GymPro — Complete Project Audit

Date: 2026-12-04 · Commit audited: `19d6c3b` (main) · Auditor: Devin

## 1. Executive summary

| Area | Verdict |
|---|---|
| Backend | **B+** — solid authz/tenant model; all confirmed defects fixed; 181/181 tests pass |
| Frontend | **B** — builds clean, 113/113 unit tests, lint 0 errors; Playwright not re-run this audit |
| CI/CD | **B** — GYM-01 lockfile path fixed; rules-emulator job unverified on CI |
| Security | **B** — Firebase project identity now enforced; prod TLS verification enforced; payment webhook hardened |
| Data layer | **B** — Flyway V1–V11 apply cleanly on `gympro_it` (Hibernate `validate` passed in tests) |

**Overall verdict: B — staging/deployable pending external verification (CI run, live Razorpay/SMTP).**

## 2. Repository baseline

- Branch `main`, HEAD `19d6c3b`. Stack: React 19/Vite 7/Tailwind; Java 25/Spring Boot 3.5.6; TiDB Cloud (MySQL); Firebase Auth; Razorpay; Vercel+Render.
- Migrations: V1–V11 under `backend/src/main/resources/db/migration/` (verified on disk).
- Test DB for integration tests: local MySQL `gympro_it`@localhost:3307 (Flyway + Hibernate validate exercised on every `@SpringBootTest`).

## 3. Findings & fixes (GYM checklist)

| ID | Issue | Status | Evidence |
|---|---|---|---|
| GYM-01 | CI npm cache lockfile path | **Fixed** | `.github/workflows/ci.yml` — added `cache-dependency-path: frontend/package-lock.json` |
| GYM-02 | Firebase project identity unverified | **Fixed** | `FirebaseAuthProvider` now (a) rejects service-account `project_id` ≠ `FIREBASE_PROJECT_ID`, (b) rejects a pre-initialized `FirebaseApp` for a different project. 5 new tests incl. real RSA-key SA fixtures — 14/14 pass |
| GYM-03 | Prod DB TLS not requiring hostname verification | **Fixed** | `ProductionConfigValidator.hasVerifiedTls()` — requires `sslMode=VERIFY_IDENTITY/VERIFY_CA` or `useSSL+verifyServerCertificate=true`; 2 new tests — 15/15 pass |
| GYM-04 | Staging launcher exec/trap cleanup | **N/A** | `scripts/start-staging.sh` was deleted in `19d6c3b` (staging support removed) |
| GYM-05 | Launcher sources shell env file | **N/A** | Same — file deleted |
| GYM-06 | Membership expiry used server-local date | **Fixed** | `MembershipExpiryScheduler` now iterates orgs, uses `OrgContextService.orgZone()` per org, cron `0 0 * * * *` (hourly); new repo queries `findByOrganizationIdAndExpiryDate{Before,}AndStatus`; 4 new tests — idempotent (Active-only selection) |
| GYM-07 | Attendance branch filter after pagination | **Fixed** | `/api/attendance/history` now uses `findByOrganizationIdAndBranchIdOrderByCheckInDesc` — filter in SQL before `PageRequest`. Same bug found & fixed in `PaymentController.list` |
| GYM-08 | Importer JSON keys → SQL identifiers | **Fixed** | `MigrationImportRunner` builds column allowlist from `INFORMATION_SCHEMA.COLUMNS`, skips unknown fields, backtick-quotes identifiers, `@Transactional` on run |
| GYM-09 | README stale | **Fixed** | V1–V11, 181 backend / 113 frontend tests, 29 Playwright specs, badge 294 |
| GYM-10 | Phase I staging report outdated | **N/A** | Report deleted with staging removal |
| GYM-11 | Firebase default alias | **Fixed** | `.firebaserc` aliases pointed at nonexistent `gympro-dev`/`gympro-prod`; now `default`+`production` = real project `gym-management-1d3a8`, `dev` alias removed — CLI commands can no longer target a wrong project |
| GYM-12 | Browser staging smoke tests | **N/A** | Staging environment removed |
| GYM-13 | Razorpay/SMTP live tests | **Blocked** | No test credentials available; webhook/verify paths are unit-covered by signature logic; live call not fabricated |
| GYM-14 | npm advisories (grpc-js) | **Confirmed, not fixable upstream** | `@firebase/firestore` pins `@grpc/grpc-js ~1.9.0`; advisory range `<=1.13.5` has no patched 1.9.x. Browser bundle doesn't execute grpc-js (WebChannel transport); risk residual-low. `npm audit --audit-level=critical` (CI gate) passes — no criticals |

## 4. Additional defects found & fixed this audit

| Severity | File | Issue | Fix |
|---|---|---|---|
| High | `DashboardController` | `monthly_revenue`/`pending_payments` computed in Java over a capped 1000-row page, month boundary in `systemDefault` zone not org zone | DB aggregates `sumCompletedRevenue`/`countPending` (org+branch scoped, `createdAt >= monthStart@orgZone`) |
| Medium | `PaymentGatewayController.verify` | Staff-supplied `member_id` not validated against org → cross-tenant member reference possible | Reject `member_id` not belonging to `X-Org-Id` |
| Low | `PaymentGatewayController.hmacEquals` | `equalsIgnoreCase` non-constant-time | `MessageDigest.isEqual` |

## 5. Security assessment

- **AuthN**: Firebase ID tokens verified via Admin SDK; fail-closed in production; project identity now enforced (SA `project_id` + pre-initialized app).
- **AuthZ**: 24/25 controllers use `OrgContextService.require*` role+org checks; `MeController` correctly returns caller-scoped data only. Public chain limited to health/plans/key-validation/webhooks/OPTIONS.
- **Tenant isolation**: `X-Org-Id` + membership verification per request; repository-level org filters; integration tests (`RepositoryIsolationTest`, `PublicApiSecurityTest`) pass.
- **Payments**: checkout HMAC verified before trust; order↔payment match; idempotent on `razorpay_payment_id`; webhook raw-body HMAC; member role can't set arbitrary `member_id`.
- **Secrets**: none in repo; `.env*` gitignored; validator logs names only.
- **CORS**: explicit origin list, no credentials, wildcard rejected in prod.

## 6. Test results (executed this audit)

| Suite | Passed | Failed | Skipped | Command |
|---|---:|---:|---:|---|
| Backend `mvn test` | 181 | 0 | 0 | `cd backend && mvn test` |
| Frontend Vitest | 113 | 0 | 0 | `npm run test` |
| Frontend ESLint | 0 errors, 51 warnings | — | — | `npm run lint` |
| Frontend build | PASS | — | — | `npm run build` |
| Playwright | not run | — | — | requires dedicated stack; 29 specs present |
| Firebase rules | not run | — | — | requires emulator; CI job exists |
| CI (GitHub) | not verifiable | — | — | `gh` unauthenticated; workflow fix applied statically |

## 7. Changed files

- `.github/workflows/ci.yml` — npm cache path
- `backend/.../security/FirebaseAuthProvider.java` — project-identity enforcement
- `backend/.../security/FirebaseAuthProviderTest.java` — +5 identity tests (14 total)
- `backend/.../config/ProductionConfigValidator.java` — verified-TLS requirement
- `backend/.../config/ProductionConfigValidatorTest.java` — +2 TLS tests (15 total)
- `backend/.../jobs/MembershipExpiryScheduler.java` — per-org timezone expiry, hourly
- `backend/.../jobs/MembershipExpirySchedulerTest.java` — new, 4 tests
- `backend/.../repository/MemberRepository.java` — +2 per-org expiry queries
- `backend/.../repository/PaymentRepository.java` — +2 aggregate queries
- `backend/.../attendance/AttendanceController.java` — branch filter pre-pagination
- `backend/.../payments/PaymentController.java` — same fix
- `backend/.../payments/PaymentGatewayController.java` — member_id org check, constant-time HMAC
- `backend/.../dashboard/DashboardController.java` — DB aggregates, org timezone
- `backend/.../migration/MigrationImportRunner.java` — column allowlist, transactional
- `frontend/package-lock.json` — grpc-js 1.14.7 for firebase-tools chain (transitive)
- `.firebaserc` — aliases corrected to `gym-management-1d3a8`
- `README.md` — counts/migrations updated

## 8. Remaining risks / blockers

1. **CI unverified** — `gh` CLI not authenticated; workflow fix is statically correct but the Firestore-rules emulator step may need Java/setup review on first run.
2. **Razorpay/SMTP live paths** — no credentials; signature logic reviewed, not live-tested.
3. **Playwright** — 29 specs exist; not executed this audit (needs isolated stack).
4. **grpc-js advisory** — unfixable until `@firebase/firestore` updates; browser runtime unaffected.
5. **Webhook `notes.org_id`** — trusted because HMAC-verified and notes originate from `create-order`; if Razorpay payload ever lacks notes, `organizationId` may be null → 500/retry. Low.

## 9. Git status

- Branch `main`; all changes **uncommitted** per instructions. `git diff --check` clean.
