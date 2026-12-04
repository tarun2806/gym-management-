# Final Staging Acceptance Report — GymPro

Date: Phase 12. Verdict at end. Evidence-based; nothing marked PASS on
inspection alone where runtime proof is required.

## Scoreboard (25 areas)

| # | Area | Status | Evidence | Blocker / owner action |
|---|---|---|---|---|
| 1 | Application health | PASS (code) | `/api/health` permitAll, liveness; staging runtime NOT TESTED | Deploy to staging + curl |
| 2 | Firebase authentication | BLOCKED | Filter verifies tokens, syncs verified claims; no runtime auth test possible without staging project | Staging Firebase project + test accounts |
| 3 | Platform-admin access | PASS (tests) | `PLATFORM_ADMIN_EMAILS` allow-list, verified-email match only; never demotes | Set env var on staging |
| 4 | Activation key redeem | NOT TESTED | Transactional redeem + retry-safe (Phase 4 tests); needs staging runtime | Staging deploy |
| 5 | Org onboarding | NOT TESTED | Same as above | Staging deploy |
| 6 | Owner/admin permissions | PASS (tests) | Capability checks + role resolution from MySQL; Phase 3–6 suites | — |
| 7 | Branch isolation | PASS (tests) | `ControllerBranchIsolationTest`, `X-Branch-Id` validation | — |
| 8 | Member management | PASS (tests) | Phase 5 ops tests; org-scoped CRUD | — |
| 9 | Staff/trainer invitations | PASS (tests) | Hash-only tokens, rotation, single-use, revoke/expire; email send BLOCKED | SMTP env vars |
| 10 | Subscription creation/history | PASS (tests+UI) | V7 table, price snapshot, dedupe guard (P9-1), member modal UI | — |
| 11 | Payment idempotency | PASS (tests) | `(org, key)` unique, replay/conflict/concurrency — Phase 6 | — |
| 12 | Razorpay test-mode flow | BLOCKED | Signature/HMAC/idempotency verified in code+unit tests; no live test keys | Razorpay test keys + webhook secret |
| 13 | Attendance & timezone | PASS (tests) | Org-local dates via `organizations.timezone`; UTC migration pending approval | Decision 1 |
| 14 | Dashboard aggregates | PASS (tests) | Org-scoped counts, expired/expiring/pending (Phase 5) | — |
| 15 | Org settings | PASS (tests+UI) | Timezone IANA picker, PUT validation | — |
| 16 | SMTP invitation delivery | BLOCKED | `email_sent` truthful, link survives failure; no SMTP configured | `SPRING_MAIL_*` on Render |
| 17 | English-only UI | PASS | `lang="en"`, `translate="no"`, `notranslate` + meta verified in build; 0 non-English strings in source | Post-deploy spot check |
| 18 | Mobile responsiveness | PASS (partial) | Playwright viewport specs pass unauthenticated; authenticated flows NOT TESTED | Authenticated E2E creds |
| 19 | Error handling | PASS | Proper status codes, no stack traces/secrets in responses or logs (Phase 10 audit) | — |
| 20 | DB migration compatibility | PASS | Flyway V1–V11 validated on MySQL 8.4; `ddl-auto=validate`; additive-only | Apply V9–V11 to prod after backup |
| 21 | Backup & PITR | BLOCKED | Runbook ready; requires TiDB Cloud console | Console verification + pre-migration snapshot |
| 22 | Dependency security | PASS w/ caveat | websocket-driver fixed (0.8.3); grpc-js advisory open — upstream unpatched, exposure limited to Firestore transport | Firebase 13 upgrade decision |
| 23 | Backend tests | PASS | **157/157** this phase | — |
| 24 | Frontend tests | PASS | Vitest **113/113**, ESLint 0 errors, build clean | — |
| 25 | Authenticated Playwright | BLOCKED | 39 pass / 0 fail / **28 skipped** — credential-gated | `E2E_*` env vars + staging accounts |

## Tally

- **PASS: 15** (code/test-verified)
- **BLOCKED: 6** (Firebase auth runtime, Razorpay e2e, SMTP, backups,
  authenticated Playwright, onboarding runtime checks)
- **NOT TESTED: 2** (activation-key redeem, org onboarding — need staging)
- **FAIL: 0** — no confirmed blocking defect

## Open critical/high issues

- None at code level. Highest residual: `@grpc/grpc-js` advisory (high,
  transitive, upstream-unpatched) — P11-2.

## External blockers (all owner actions)

1. Staging Firebase project + 7 test accounts → unblocks items 2, 18(part),
   25 and the NOT TESTED onboarding flows.
2. `SPRING_MAIL_*` on Render → item 16.
3. Razorpay test keys + webhook → item 12.
4. TiDB Cloud console backup/PITR check + snapshot → item 21.
5. Firebase 13 upgrade approval (fixes rules-unit-testing mismatch;
   grpc-js still unpatched upstream) → item 22 residual.

## Product decisions pending

1. **UTC attendance migration** — dual-write plan documented (Phase 9 §3).
   Data impact: additive nullable UTC columns; legacy rows keep org-local
   meaning. Rollback: drop new columns. Risk: low. Staging tests: DST
   boundary + org-tz date correctness + dashboard parity.
2. **Permission asymmetries** — trainer∉OPS, staff∉finance, BM∉finance.
   Current behavior preserved; needs product confirmation.
3. **Global user deletion** — owner-only, preserved.

## Release decision: **B — STAGING READY**

Evidence: zero confirmed defects, all runnable suites green, tenant
isolation/payment/invite/subscription integrity test-verified. Not C:
authenticated E2E, SMTP delivery, Razorpay e2e, and backup/PITR evidence
all require owner credentials/access that do not yet exist. Not A: no
blocking defect found.

**This verdict does not authorize deployment.**
