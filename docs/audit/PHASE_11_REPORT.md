# Phase 11 Report — Staging Readiness & Blocker Closure

## 1. Executive summary

Operational hardening phase: audited the two npm advisories from Phase 10,
fixed the safely-fixable one, and produced the full staging runbook set.
No application code changed. One lockfile change (`websocket-driver`
0.7.5 → 0.8.3) re-verified with Vitest 113/113.

## 2. What was inspected

- `frontend/package-lock.json` dep tree for `websocket-driver`,
  `@grpc/grpc-js`, `faye-websocket`, `@firebase/database`
- `frontend/src/lib/firebase.js` imports (app/auth/firestore only)
- `e2e/helpers.js` + all spec skip conditions
- `application.yml`, `SecurityConfig`, `FirebaseTokenFilter`,
  `RateLimitFilter`, Razorpay controllers (prior phases, re-confirmed)
- `STAGING_ACCEPTANCE_CHECKLIST.md`, `DEFECT_REGISTER.md`

## 3. Workstream A — Firebase advisories

**websocket-driver (critical) — FIXED.**
Chain: `firebase@12.19.0 → @firebase/database@1.1.5 → faye-websocket@0.11.4
→ websocket-driver@0.7.5`. `npm audit fix` (non-breaking) bumped it to
**0.8.3** — within faye-websocket's `>=0.5.1` range. RTDB is not imported
anywhere in `src/`; this was defense-in-depth anyway. Vitest re-run: green.

**@grpc/grpc-js (high) — documented, not force-fixed.**
Chain: `@firebase/firestore → @grpc/grpc-js@1.9.16` (firestore pins `~1.9.0`).
Even the latest `@firebase/firestore@4.20.0` still pins `~1.9.0` —
**upstream Firebase has not shipped a patched release**. `npm audit`'s only
automatic "fix" is downgrading firebase to 9.14 (rejected — would break
the app). Forcing an `overrides` bump to 1.14.x risks gRPC API breakage in
the Firestore transport — not justified without staging verification.
Recommendation: monitor firebase releases; apply override only after a
staging soak test. Real-world exposure is limited (Firestore client
transport, not the internet-facing attack surface).

**Incidental finding:** `@firebase/rules-unit-testing@6.0.0` (devDep)
requires `firebase@^13` → npm flags installed firebase as "invalid".
Dev-only; align versions in the planned Firebase 13 upgrade.

## 4. Workstreams B–F — operational docs created

| Doc | Covers |
|---|---|
| `docs/operations/TIDB_DISASTER_RECOVERY_RUNBOOK.md` | Backup/PITR verification, RPO≤24h/RTO≤4h proposal, isolated restore test, pre-migration snapshot rule |
| `docs/operations/DEPLOYMENT_CONFIGURATION_CHECKLIST.md` | Every env var with source file, required/optional, Render vs Vercel; no secret values |
| `docs/operations/SMTP_SETUP_AND_VERIFICATION.md` | `SPRING_MAIL_*`/`MAIL_FROM` vars, setup, staging verification, truthful `email_sent` behavior |
| `docs/operations/PLAYWRIGHT_STAGING_SETUP.md` | All 8 `E2E_*` vars, 7 staging personas, run command, skip-not-pass rule |
| `docs/operations/RAZORPAY_STAGING_TEST_PLAN.md` | 12-scenario test matrix; automated coverage mapped; live e2e blocked on test keys |

## 5. Workstream G — checklist updated

`STAGING_ACCEPTANCE_CHECKLIST.md` gained a Phase 11 status table:
10 areas PASS (code/test-verified), 5 BLOCKED on owner credentials
(Firebase staging accounts, SMTP, Razorpay test keys, TiDB console,
authenticated E2E), remainder NOT TESTED pending staging runtime.
Nothing marked PASS on inspection alone where runtime proof is required.

## 6. Untouched decisions (per instructions)

- UTC attendance dual-write migration — plan documented (Phase 9 §3),
  not implemented. Data impact: additive nullable UTC columns, legacy rows
  stay org-local; rollback = drop new columns; risk = low; staging tests =
  DST boundary + org-tz date correctness.
- Permission asymmetries — unchanged.
- Global user deletion — owner-only, unchanged.

## 7. Test results (executed)

| Suite | Result |
|---|---|
| Backend `mvn clean test` | **157/157** (Phase 10 run; no backend changes since) |
| Vitest | **113/113** — re-run after lockfile change |
| ESLint | 0 errors / 51 pre-existing warnings |
| Build | success, no sourcemaps |
| Playwright | not re-run (no app code changed); 39 pass / 0 fail / 28 skipped stands |

## 8. Files changed

- `frontend/package-lock.json` (+`package.json` untouched — audit fix was
  lockfile-only transitive bump)
- `docs/operations/` × 5 new runbooks
- `docs/audit/PHASE_11_REPORT.md`, `STAGING_ACCEPTANCE_CHECKLIST.md`,
  `DEFECT_REGISTER.md`

## 9. Remaining blockers — all owner actions

1. Staging Firebase project + 7 test accounts → unblocks 28 Playwright specs.
2. `SPRING_MAIL_*` on Render → email delivery verification.
3. Razorpay **test** keys + webhook → live e2e per test plan.
4. TiDB Cloud console → backup/PITR evidence + pre-V9–V11 snapshot.
5. Firebase 13 / grpc-js remediation timing decision.
6. Approvals: UTC migration, permission matrix, deletion policy.

## 10. Risks & rollback

- websocket-driver bump: lockfile-only, revert = `git checkout
  package-lock.json`; runtime path unused anyway.
- grpc-js override (if later approved): test Firestore reads/writes in
  staging first; rollback = remove override.
- All ops docs are additive; checklist statuses can be re-marked as
  staging evidence arrives.

**No commits, pushes, deploys, migrations, or env changes. Stopped —
awaiting review.**
