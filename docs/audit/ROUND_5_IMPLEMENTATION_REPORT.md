# Round 5 — Implementation Report

Date: 2026-12-04 · Auditor: Devin

## Implemented this round

**Plan-delete referential integrity fix**
- `MembershipPlanController.delete` now checks `memberRepository.existsByPlanId(id)` and `subscriptionRepository.existsByPlanId(id)`; returns **409 CONFLICT** ("deactivate it instead") when referenced — previously the FK constraint produced an unhandled 500.
- New repo methods: `MemberRepository.existsByPlanId`, `MemberSubscriptionRepository.existsByPlanId`.
- Regression test `planDeleteRejectsReferencedPlan` added to `Phase5OperationsTest` (11/11 pass).

## API coverage verified (already existed — no duplicates added)

| Capability | Endpoint(s) | AuthZ |
|---|---|---|
| Gym settings get/put | `GET/PUT /api/settings/{gym_info,app_preferences}` | member read / owner+admin write, org-scoped key `{orgId}:{key}` |
| Membership plans | `GET/POST /api/membership-plans`, `PUT/DELETE /{id}` | `requirePlanAdmin`/owner+admin; org filter on update/delete |
| Members CRUD + deactivate | `/api/members` full set | org+branch scoped |
| Subscription history/renew/cancel | `GET /api/members/subscriptions`, `recordSubscription` (dedupe), plan-change auto-cancel | org-scoped; idempotent |
| Attendance, trainers, classes, bookings, equipment, inventory, payments, payroll, expenses, PT, workout/diet plans, invoices, notifications, dashboard, reports data | all `/api/*` controllers | `OrgContextService` role+org checks |
| Platform admin | `/api/platform/*` keys, plans, orgs, metrics | `platform_admin` flag only |

## Firestore rules
No changes this round — Round 2 lockdown already denies all legacy business collections; verified compatible (app uses zero Firestore data paths). 149/149 emulator tests pass.

## Migration plan (Firestore → MySQL, NOT executed)

| Source | Target | Mapping |
|---|---|---|
| `settings/gym_info` doc | `settings` (`{orgId}:gym_info`) | fields map 1:1 into JSON value; needs target orgId (owner's org) |
| `settings/app_preferences` doc | `settings` (`{orgId}:app_preferences`) | same |
| `membership_plans` docs ×3 | `membership_plans` rows | name→name, price→price (₹→numeric), duration→duration, features→features, status→status; new UUID ids; organization_id=owner org |
| `users` docs | `users` | already exist (2 rows); role field dropped by design |

Safe path: owner re-enters via admin UI (simplest, ~5 min) OR console-export Firestore → JSON → `MIGRATION_IMPORT_DIR` one-shot importer. Rollback: Firestore untouched; MySQL rows are additive.

## Test results
- `Phase5OperationsTest`: 11/11 (incl. new 409 test)
- Full `mvn clean test`: **182/182** pass (was 181; +1 regression test)
- Frontend Vitest 113/113, ESLint 0 errors, build PASS (unchanged this round)
- Rules emulator: 149/149

## Remaining blockers
- Firestore→MySQL data entry/migration (owner action)
- Owner onboarding (activation key) not yet run on `gympro` DB
- Live Firestore rules deployment still pending owner approval
- Authenticated Playwright blocked on 7 test Firebase accounts
