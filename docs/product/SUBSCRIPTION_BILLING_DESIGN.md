# Round 17 Subphase A — Platform Subscription & Billing: Architecture Inspection and Design

Status: **DESIGN ONLY — no implementation authorized or performed**
Owner-approved policies incorporated: INR · monthly+annual · 30-day trial · 3-day grace.
Onboarding model confirmed (Round 17 addendum): **request-based** — public
contact form → platform-admin approval → manual key delivery → redemption.
See `REQUEST_BASED_ONBOARDING_DESIGN.md`. The 30-day trial still starts inside
the atomic redemption transaction; public pricing may display plans but owners
request activation rather than checking out directly.

## 1. Current architecture (verified in source + production DB)

### Data model (V7__subscriptions.sql, forward-only)

- `subscription_plans`: name, description, `annual_price DECIMAL(12,2)`,
  `currency` (default INR), `billing_interval` (MONTHLY/YEARLY),
  `duration_days`, `trial_eligible`, `features` (TEXT), status.
  **No monthly price column** — one price field only.
- `organization_subscriptions`: one row per org (unique org_id), status
  (TRIALING/ACTIVE/PAST_DUE/CANCELLED/SUSPENDED), trial_start/end,
  subscription_start/end, next_renewal_date, cancelled_at/reason.
- `subscription_payments`: org_id, subscription_id, plan_id, amount,
  currency, status, razorpay_order_id/payment_id (both UNIQUE), purpose,
  period_start/end.
- `subscription_events`: audit trail.

### Service layer — `SubscriptionService`

- `TRIAL_DAYS = 14` ⚠️ (approved policy is **30**)
- `SUBSCRIPTION_DAYS = 365` hardcoded — **no monthly duration support**
- `effectiveStatus()` — time-derived: TRIALING→EXPIRED after trial_end;
  ACTIVE/PAST_DUE→EXPIRED after subscription_end; SUSPENDED/CANCELLED sticky.
  **No GRACE_PERIOD state exists.**
- `hasEntitlement()` — TRIALING/ACTIVE/PAST_DUE entitled; everything else not.
- `createTrial()` — idempotent (one sub row per org), uses **first active
  plan** for snapshot, `trial_end = now + 14d`.
- `activatePaidSubscription()` — row lock (`findByOrganizationIdForUpdate`),
  extends ACTIVE from existing end else from now, always +365d,
  idempotent via `paymentAlreadyProcessed(razorpayPaymentId)`.
- `subscriptionView()` — exposes effective status, dates, days_remaining,
  entitled flag.

### Enforcement — `OrgContextService.checkOrgStanding()`

Runs inside `requireRole()` for back-office roles only:
- org `suspended` → 403 `organization_suspended`
- sub `SUSPENDED` → 403
- `!hasEntitlement` → **402 `subscription_expired`**
- Orgs with **no subscription row are grandfathered as entitled**.
- Billing endpoints (`/api/me/subscription`, `/api/subscription/*`) don't use
  `requireRole` → owners keep billing access after expiry ✓ (matches policy).

### API — `SubscriptionController`

- `GET /api/me/subscription` — owner-only (membership-derived org, X-Org-Id
  disambiguation for multi-org owners).
- `GET /api/subscription/plans` — public active plan catalog.
- `POST /api/subscription/checkout` — Razorpay order; **amount computed
  server-side** `annual_price * 100` paise; notes carry org_id/plan_id;
  records pending payment.
- `POST /api/subscription/verify` — HMAC-SHA256 signature check →
  `payments.fetch` confirms `captured` → order↔org match →
  `activatePaidSubscription`. **Idempotent.** Browser redirect alone never
  activates ✓.
- Separate `PaymentGatewayController` handles member-facing membership
  payments (different `payments` table) — out of scope.

### Production state (verified)

- `subscription_plans`: **0 rows** — plan catalog empty (known R14 blocker).
- `organization_subscriptions`: 1 row — "power fitness" org, TRIALING,
  trial 2026-12-05 → 2026-12-19 (**14-day trial, must be preserved**).

### Frontend

- `Subscription.jsx` — owner billing page: trial countdown, plan cards,
  Razorpay checkout.js → `/api/subscription/checkout` + `/verify`.
  **Annual-only UI** (`annual_price`, "/year").
- Marketing pages hardcode "14-day trial" copy (Features, Pricing, Home).
- No grace-period UI; 402 handling not visibly surfaced.

## 2. Gap analysis vs approved policies

| Policy | Current state | Gap |
|---|---|---|
| 30-day trial | `TRIAL_DAYS=14` | Change constant; existing rows untouched |
| 3-day grace | No grace state; TRIALING→EXPIRED instant | New effective-status derivation + entitlement window |
| Monthly billing | `SUBSCRIPTION_DAYS=365`, annual_price only | Interval-aware duration + price selection |
| INR | `currency` default INR, plan-driven | Already compliant; enforce at checkout |
| Paise/precise money | `DECIMAL(12,2)` + `movePointRight(2)` | Compliant; keep |
| Server-side amounts | checkout uses plan record | Compliant |
| Grace restrictions | 402 blocks all `requireRole` ops | Need billing-allowlist + grace deadline exposure |
| Lifecycle states | TRIALING/ACTIVE/PAST_DUE/CANCELLED/SUSPENDED/EXPIRED(effective) | Add GRACE_PERIOD/PAYMENT_REQUIRED/PAYMENT_PENDING derivation |

## 3. Proposed design (for review — NOT implemented)

### 3.1 Trial = 30 days

- `SubscriptionService.TRIAL_DAYS = 30`; update "14-day trial started" event
  text and `OwnerRegistrationController` comment.
- `createTrial` already idempotent + inside registration transaction →
  repeated logins/activations cannot reset or duplicate. No schema change.
- Existing prod row (14-day trial ending 2026-12-19) **preserved** —
  `effectiveStatus` reads stored `trial_end`, never recomputes.
- Marketing copy "14-day" → "30-day" (Features/Pricing/Home/HowItWorks).

### 3.2 Grace period = 3 days (server-side, deterministic)

Chosen boundary: **grace runs from the moment entitlement lapses** —
`trial_end` (or `subscription_end` for paid lapse), computed on read, never
persisted per-request:

```
effectiveStatus(s, now):
  TRIALING: trial_end > now → TRIALING
            trial_end <= now <= trial_end + 3d → GRACE_PERIOD
            else → EXPIRED
  ACTIVE:   sub_end > now → ACTIVE
            sub_end <= now <= sub_end + 3d → GRACE_PERIOD  (payment lapse)
            else → EXPIRED
```

- `GRACE_PERIOD` is a **derived** status like EXPIRED today — no new column,
  no persisted deadline, retries/logins cannot restart it (pure function of
  stored end + server `Instant.now()`).
- Entitlement: `hasEntitlement` returns true for TRIALING/ACTIVE/PAST_DUE/
  **GRACE_PERIOD** → owners keep full access during grace; after grace →
  402 as today.
- `subscriptionView` exposes `grace_ends_at` (= end + 3d) and
  `grace_days_remaining` so the UI can show deadline + countdown.
- Payment pending/failed states already exist on `subscription_payments`
  (pending/completed/failed via webhook) — unchanged.

Alternative considered: persist `grace_end` column. Rejected — derived value
is simpler, cannot be tampered with, cannot desync, and needs no migration.
**Owner decision point if a persisted audit field is wanted** (cheap additive
column, still forward-only).

### 3.3 Monthly + annual billing

Schema gap: `subscription_plans` has only `annual_price`. Options:

- **A (recommended)**: add `monthly_price DECIMAL(12,2) NULL` via new Flyway
  `V12__subscription_monthly_price.sql`; keep `annual_price` for backward
  compat. `billing_interval` selects which price/ duration applies.
- B: rename to generic `price` — breaking, rejected.

`SubscriptionService`:
- Replace `SUBSCRIPTION_DAYS=365` with duration from plan:
  `periodEnd = start + plan.duration_days` (MONTHLY plan → e.g. 30d,
  YEARLY → 365d — duration_days already exists per plan).
- `activatePaidSubscription` must receive **interval** (from the pending
  payment's plan snapshot / plan record), not assume annual.
- `checkout` accepts `interval` param validated against plan's
  `billing_interval`; amount = `monthly_price` or `annual_price` per
  interval; currency forced to plan currency (INR).
- Renewal extension: extend by `duration_days` of the paid interval.

Frontend `Subscription.jsx`: interval toggle (Monthly/Annual), display both
prices, pass `interval` to checkout; marketing copy update.

### 3.4 Lifecycle mapping (no duplicate statuses)

Stored statuses stay: TRIALING, ACTIVE, PAST_DUE, CANCELLED, SUSPENDED.
Derived effective statuses add: GRACE_PERIOD, EXPIRED, NONE, PAYMENT_PENDING
(payment-level, not subscription-level — already represented by
`subscription_payments.status`).

Transitions (all server-side, event-logged):
- register → TRIALING (trial_start/end = now/+30d)
- verified payment → ACTIVE (subscription_start/end set)
- time lapse → GRACE_PERIOD (derived) → EXPIRED (derived)
- owner cancel → CANCELLED (existing fields; endpoint TBD — pending policy)
- vendor suspend → SUSPENDED (platform admin; existing)
- payment retry during grace → new pending payment → verified → ACTIVE

### 3.5 Access control during/after grace

- During GRACE_PERIOD: `hasEntitlement`=true → all `requireRole` business
  APIs work; billing endpoints already unrestricted by standing.
- After EXPIRED: 402 `subscription_expired` on business APIs; login,
  `/api/me/*`, `/api/me/subscription`, `/api/subscription/plans`,
  checkout/verify, payments history, invoices remain reachable (they don't
  go through `requireRole`/`checkOrgStanding` — verify each billing-adjacent
  controller during implementation; member-facing portal reads may need an
  explicit exemption review).
- Memberships/org rows never deleted or suspended by expiry ✓ (already true).

### 3.6 Migration plan (forward-only)

- `V12__subscription_monthly_price.sql`: `ALTER TABLE subscription_plans
  ADD COLUMN monthly_price DECIMAL(12,2) NULL;` — additive, nullable,
  safe on TiDB, no data rewrite.
- No changes to V7/V10. No production data touched.
- Plan seeding remains a **separate owner-approved action** (prices
  undecided — see §5 placeholders).

## 4. Test plan (maps to §9 requirements)

New `SubscriptionLifecycleTest` (mocked repos, no DB) + extend existing:

| Requirement | Test |
|---|---|
| 30-day trial | createTrial → trial_end − trial_start = 30d exactly |
| Existing trials preserved | effectiveStatus on stored 14-day row unchanged |
| No reset on login/re-activation | second createTrial returns same row |
| Grace = exactly 3d | effectiveStatus at end+3d−ε → GRACE_PERIOD; at end+3d → EXPIRED |
| Grace not restartable | repeated effectiveStatus calls deterministic |
| Business API restricted post-grace | hasEntitlement false → checkOrgStanding 402 |
| Billing accessible post-expiry | subscription endpoints don't call requireRole (controller test) |
| Monthly INR amount | checkout uses monthly_price×100, currency INR |
| Annual INR amount | checkout uses annual_price×100 |
| Wrong currency/amount rejected | plan currency mismatch → 4xx; tampered amount ignored (server-side) |
| Verified payment activates once | paymentAlreadyProcessed replay → already_processed, single ACTIVE transition |

Existing `SubscriptionService` tests (if any) must be updated for 30-day
constant — check `backend/src/test` during implementation.

## 5. Still-pending owner decisions (placeholders — NOT invented)

- Plan names, monthly prices, annual prices, annual discount %
- Feature entitlements per plan, branch/member limits
- Cancellation & refund policy (endpoint semantics)
- GST/tax handling (price inclusive vs exclusive)
- Whether PAST_DUE is used for failed-renewal dunning or reserved
- Grace-period persistence (derived vs stored audit column)

Plan seed proposal will carry these as `NULL`/placeholder config reviewed by
owner before any insert — **no invented pricing will be published**.

## 6. Files expected to change in Subphase B (implementation)

- `SubscriptionService.java` — TRIAL_DAYS=30, grace derivation,
  interval-aware activation
- `SubscriptionController.java` — interval param, monthly price, currency pin
- `SubscriptionPlan.java` + `V12` migration — monthly_price
- `subscriptionView` — grace fields
- `Subscription.jsx`, marketing pages — interval UI + 30-day copy
- `docs/product/*` — policy docs (per §10 of directive)
- Tests — new + updated

## 7. Risks / notes

- `findFirstByStatusOrderByCreatedAtAsc("active")` picks the trial-snapshot
  plan — with multiple plans this is arbitrary; acceptable for snapshot-only
  use but flag for plan-seeding design.
- `TRIAL_DAYS` is `public static final` — single-point change, but grep for
  other usages during implementation.
- TiDB compatibility of new ALTER: additive nullable column — safe.
- Webhook (`payment.failed`) updates `payments` table only; subscription
  renewal failure states would need explicit design if auto-renewal is added
  later — out of scope now (manual checkout model).
