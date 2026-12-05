# GymPro Platform Pricing & Entitlements

Status: **owner-approved prices; seeded locally; production seed pending approval**
Last updated: Round 17

## Approved pricing (owner-confirmed)

Currency: **INR**. Billing: **monthly and annual**. Annual = **10 × monthly**
(two months free). Base prices only — **no GST, discounts, setup or
transaction fees added**. GST treatment requires confirmation before public
commercial launch.

| Plan | Code | Monthly | Annual | Branches | Active members | Staff accounts |
|---|---|---:|---:|---:|---:|---:|
| Starter | `starter` | ₹999 | ₹9,990 | 1 | 300 | 5 |
| Professional | `professional` | ₹1,999 | ₹19,990 | 3 | 1,000 | 20 |
| Enterprise | `enterprise` | ₹3,999 | ₹39,990 | 10 | 5,000 | 100 |

## Feature entitlements (proposal metadata — NOT enforced)

Seeded into `subscription_plans.features` as JSON:

- **Starter**: member management, membership management, membership renewals,
  attendance tracking, basic dashboard, basic reports, standard support.
- **Professional**: everything in Starter + trainer management, class
  scheduling, workout and diet plans, advanced reports, multi-branch
  management, priority support.
- **Enterprise**: everything in Professional + centralized multi-branch
  operations, advanced role/permission management, consolidated reporting,
  priority onboarding, priority support.

**Enforcement status: NONE of the branch/member/staff limits are
backend-enforced today.** They are stored as plan metadata for future
entitlement checks. Do not represent them as enforced restrictions.
`Organization.maxBranches` exists as an org-level setting unrelated to plans.

## Schema (V12__subscription_monthly_price.sql)

- `subscription_plans.monthly_price DECIMAL(12,2) NULL` — annual_price retained;
  a plan can offer both intervals unambiguously.
- `subscription_plans.code VARCHAR(30) UNIQUE NULL` — stable seed identifier.
- `subscription_payments.billing_interval VARCHAR(20) NULL` — records which
  interval was purchased so activation extends correctly.

TiDB note: adding a column and an index on it in one ALTER fails (error 1072)
— V12 uses separate statements.

## Billing behavior

- `POST /api/subscription/checkout` accepts `interval` = `MONTHLY`|`ANNUAL`
  (default ANNUAL for backward compatibility). Amount is always computed
  server-side from the plan's price column — never client input.
- MONTHLY duration = 30 days; ANNUAL = plan `duration_days` (365).
- `/verify` passes the recorded interval to activation; extension uses the
  purchased interval's duration.
- INR only in practice; `currency` comes from the plan record.

## Seeding

`PlanSeedRunner` (`app.plans.seed-enabled=true`, env
`APP_PLANS_SEED_ENABLED`) — **disabled by default** so it never auto-runs on
deploy. Idempotent:

- Match by `code` → update commercial fields in place (id preserved → existing
  `organization_subscriptions.plan_id` references stay valid; `status`
  preserved so admin activate/deactivate is not reverted).
- Name collision with a different/missing code → logged conflict, skipped —
  custom admin plans are never silently replaced.
- Verified locally: 3 created on first run; local DB also contains a
  pre-existing custom plan ("Annual Pro", code NULL) left untouched.

To seed an environment: set `APP_PLANS_SEED_ENABLED=true` and restart once,
then unset. **Do not run against production without explicit approval.**

## Local verification (2026-12-05)

- Flyway V12 + V13 applied on local MySQL 8.4.
- `subscription_plans`: starter/professional/enterprise rows with correct
  monthly/annual INR prices, `billing_interval=BOTH`, status active.
- `PlanSeedRunnerTest` 4/4, `SubscriptionIntervalTest` 5/5,
  `PublicApiSecurityTest` 7/7 (real MySQL), frontend vitest 113/113, ESLint clean.

## Known limitations / pending

- Plan limit enforcement: not implemented (metadata only).
- Public pricing page shows plans but CTA routes to contact/request flow —
  the dedicated `/request-activation` page arrives with onboarding Subphase H.
- GST/tax treatment, discounts, cancellation/refund policy: owner decisions
  pending — not implemented.
- Marketing pages still contain some "14-day trial" copy; trial length moves
  to 30 days with the subscription-billing subphase.
