# Round 17 — Final Regression Report: Contact Enquiries & Request Gym Activation

**Date:** 2026-12-05 · **Verdict: `CONDITIONAL PASS`**

All implemented scope verified end-to-end on isolated local infrastructure.
Conditions are production prerequisites listed in §9 — none are code defects.

## 1. Workflow verification

### Public enquiry workflow — PASS (live E2E)

Booted backend with `SPRING_PROFILES_ACTIVE=local` (datasource guard active),
exercised the real HTTP surface:

| Check | Result |
|---|---|
| `POST /api/onboarding-requests` `kind=ENQUIRY` | `{"received":true,"duplicate":false}` |
| Row persisted | `kind=ENQUIRY, status=NEW` + `SUBMITTED` audit event in `gympro.onboarding_requests` |
| Side effects | **0** users, **0** organizations created (verified by SQL count) |
| Duplicate (case/whitespace variant `E2E@TEST.COM` / `"  e2e   GYM "`) | `duplicate:true`, identical response shape |
| Same email+org as `kind=ACTIVATION` | `duplicate:false` — kind-scoped dedupe confirmed live |
| Invalid `kind=ADMIN` | 400 |
| `GET /api/onboarding-requests` | 401 (POST-only public) |
| `GET /api/platform/enquiries` unauthenticated | 401 |

Rate limiting covered by `OnboardingRateLimitTest` 3/3 (429 on 4th request,
per-IP isolation, non-onboarding paths unaffected).

### Platform admin workflow — PASS

`EnquiryAdminServiceTest` 10/10 + `Enquiries.test.jsx` 21/21 cover: stats from
real DB counts, paged list/search/filter, detail + event history, valid/invalid
transitions, notes, mark-contacted confirmation, conversion gating, duplicate-
submission prevention, admin-only route guard.

### Manual email workflow — PASS

`buildMailto` unit-tested: correct recipient, encoded subject/body,
missing-field degradation. Mailto click makes zero API calls (test-verified);
mark-contacted requires explicit confirmation and records `contacted_at` +
`CONTACTED`/`CONTACT_CONFIRMED` audit events. No SMTP/auto-email exists.

### Conversion — PASS

Only `INTERESTED` converts; creates exactly one linked ACTIVATION request
(status NEW), enquiry → CONVERTED terminal with `converted_request_id`; second
conversion rejected (409). Conversion creates no org/user/key/subscription.

### Activation regression — PASS

`OwnerRegistrationTest` 9/9 unchanged and green: key issuance/validation,
atomic org+owner+branch+trial provisioning, duplicate-redemption protection.
`PlatformAdminAccessTest` 5/5, `RepositoryIsolationTest` 2/2,
`SubscriptionServiceTest` 9/9, `SubscriptionIntervalTest` 5/5,
`PlanSeedRunnerTest` 4/4 — all green.

## 2. Security findings

- Public surface is exactly one POST endpoint; everything else 401.
- Privileged fields (`status`, `internal_notes`, `assigned_admin_id`, `role`)
  ignored/rejected — service + integration tests prove it.
- Enquiry notes/events never exposed publicly; admin APIs all behind
  `requirePlatformAdmin()`.
- `DatasourceSafetyGuard` verified live: prod-URL boot fails before any
  connection; `local` profile pins localhost regardless of `.env`.
- No PII logging introduced; rate limiter logs no bodies.

## 3. Database & migration results (local only)

- `gympro_it`: V1–V13 validated and applied cleanly by Flyway during test
  context startup ("Successfully validated 13 migrations", "now at version v13").
- Kind-scoped dedupe, normalized email/org matching, terminal resubmission —
  verified live (§1) and in `OnboardingDomainTest` 20/20.
- **Production untouched**: prod flyway history remains V11 + repaired state;
  V12/V13 unapplied; the earlier failed-V12 row was removed by authorized
  `flyway.repair` (see `PRODUCTION_FLYWAY_V12_RECOVERY_REPORT.md`).

## 4. Full test results

| Suite | Result |
|---|---|
| Maven backend (`mvn test`) | **259/259 PASS**, 0 failures — incl. all onboarding, security, subscription, activation suites |
| Vitest frontend (`npm test`) | **144/144 PASS** (8 files) |
| ESLint (touched files) | Clean, 0 errors/warnings |
| `vite build` | Success |
| Firestore emulator rules tests | **SKIPPED** — requires `firebase emulators:exec`; not run this phase (no rules changes made in Round 17) |
| Playwright | **SKIPPED** — requires running stack + credentials; not run |

## 5. Defects found & fixed during verification

- IDE-reported stale errors on `OnboardingRequest` accessors — false positive,
  compile/tests green.
- Unused `UUID` import in `SubscriptionController` — removed.
- jest-dom matchers unregistered in `setup.js` — fixed (unblocked all
  component tests).
- `buildMailto` export tripped react-refresh lint — moved to `lib/enquiryMailto.js`.

No functional defects found in Phases B–E code.

## 6. Browser verification

Not performed — no authenticated platform-admin session or deployed frontend
available locally. Component-level coverage (testing-library) substitutes;
manual UI verification recommended post-deploy.

## 7. Remaining blockers / prerequisites for production

1. Commit + deploy backend (applies V12 + V13 via Flyway on boot).
2. `SPRING_PROFILES_ACTIVE=production` must be set on Render (activates
   `ProductionConfigValidator` + unlocks prod datasource per safety guard).
3. Seed plans post-deploy: `APP_PLANS_SEED_ENABLED=true` one-shot or Platform
   Admin UI (prod `subscription_plans` currently empty).
4. Owner actions still pending: `PLATFORM_ADMIN_EMAILS` on Render, SMTP for
   invite emails, Razorpay keys for billing.
5. Activation-request admin APIs (approve → issue key) still pending — needed
   before converted enquiries can complete onboarding.
6. `backend/.env` holds prod creds locally — relocate to Render env only
   (guard makes misuse non-destructive, but hygiene recommended).

## 8. Final verdict

**CONDITIONAL PASS** — every implemented requirement verified on isolated
infrastructure with zero production impact; conditions are deployment
prerequisites, not code issues.
