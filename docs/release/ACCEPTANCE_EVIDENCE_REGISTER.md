# GymPro — Acceptance Evidence Register (Round 15)

Date: 2026-12-05 · Rule: no passwords, tokens, credentials, or personal data stored here. Refer to logs/screenshots by location only.

## Executed evidence

| Test ID | Date | Environment | Role/Scope | Workflow | Result | Evidence | Defect |
|---|---|---|---|---|---|---|---|
| ENV-01 | 2026-12-05 | prod frontend | — | Availability probe | **PASS** — HTTP 200 in 4.7s | curl output (session log) | — |
| ENV-02 | 2026-12-05 | prod backend | — | Availability probe `/api/health`, `/`, `/api/plans` | **BLOCKED/FAIL** — TCP 443 open, zero HTTP bytes >90s | curl timeouts (session log) | R15-1 |
| ENV-03 | 2026-12-05 | local | — | E2E credential presence | **BLOCKED** — no `E2E_*` env vars | env scan (names only) | R15-3 |
| CFG-01 | 2026-12-05 | source | — | `PLATFORM_ADMIN_EMAILS` semantics | Verified by code read: verified-email match, promote-only, comma-separated, env+redeploy, no auto-revoke | `FirebaseTokenFilter.java:75-86`, `MeController.java:213-228` | — |
| CFG-02 | 2026-12-05 | source | — | Graceful no-plans/no-SMTP/no-Razorpay behavior | Verified by code read: Subscription empty-state, `EmailService` returns false, payment dormant | `Subscription.jsx`, `EmailService.java`, `PaymentGatewayController` | — |

## Prepared but NOT executed (blocked)

| Category | Tests | Blocker |
|---|---|---|
| Role acceptance (7 roles) | All checklists in `ROLE_BASED_ACCEPTANCE_TEST_PLAN.md` | Backend down + no credentials + no approved org |
| Negative security (N1–N15) | Cross-tenant/branch/IDOR/privilege-escalation cases | Same |
| Core workflows | Org/branch/member/invite/trainer/plan/attendance/invoice/payment/report/notification/settings/subscription/platform | Same |
| Authenticated Playwright | `roles-admin-bm`, `crud`, `journeys`, `auth-security` specs | `E2E_*` env absent |
| DB integration | `PublicApiSecurityTest`, `RepositoryIsolationTest` (local) | Docker daemon down; CI MySQL 8.4 covers |
| Backup restore drill | TiDB restore to separate target | No authorized recovery target; TiDB console access needed |
| Live payments | Razorpay test-mode checkout | Keys unset; KYC/test keys needed; approval required |
| Email delivery | SMTP invite send | SMTP unset; approval required |

## Defects discovered

| ID | Sev | Summary | Evidence |
|---|---|---|---|
| R15-1 | P2 | Prod backend accepts TCP but never responds HTTP (>90s, all paths) | curl timeouts ENV-02 |
| R15-2 | P3 | `/api/health` DB-probe hang behavior under DB outage not runtime-verified | Phase 8 design + ENV-02 observation |
| R15-3 | P3 | No E2E test credentials configured | ENV-03 |

## Prior automated evidence (still valid, executed earlier today)

Backend `mvn test`: 196 pass / 7 DB-blocked · vitest 113/113 · ESLint 0 errors · build PASS · Firestore rules 165/165 · Playwright unauthenticated 39 pass / 6 skip.
