# Subscription Workflows — Phase 5B

## What exists (verified in code)

**Entities** (`model/`):
- `SubscriptionPlan` — id, name, description, `annual_price`, currency (INR), `billing_interval` (default YEARLY), `duration_days` (365), `trial_eligible`, `features` (TEXT), status (active/…), timestamps. **No structured limit columns.**
- `OrganizationSubscription` — one per org (unique org_id), plan_id + `plan_snapshot`, status (TRIALING default), trial_start/end, subscription_start/end, next_renewal_date, cancelled_at/reason.
- `SubscriptionPayment`, `SubscriptionEvent` — payment + audit history.

**Services**: `SubscriptionService` — central entitlement logic; statuses TRIALING/ACTIVE/PAST_DUE = entitled; orgs with no subscription row are grandfathered entitled.

**Controllers**:
- `SubscriptionController`: `GET /api/me/subscription` (self), `GET /api/subscription/plans` (public list), `POST /api/subscription/checkout`, `POST /api/subscription/verify` (Razorpay dormant).
- `PlatformAdminController`: `/api/platform/subscription-plans` GET/POST, `/{id}` PUT — **platform-admin only**.

**Enforcement**: `OrgContextService` gates org features on effective subscription status.

## Workflow states (implemented)

```
(no row) → grandfathered entitled
TRIALING → ACTIVE (payment verified) → PAST_DUE → CANCELLED/EXPIRED
cancelled_at + cancel_reason recorded; next_renewal_date tracked
```

## Gaps / not implemented

1. **Prod plans empty** — `GET /api/subscription/plans` returns `[]` on Render. Needs owner-approved plans (see proposal below).
2. **No quota enforcement** — member/trainer/branch limits don't exist in schema. `features` TEXT is descriptive only.
3. **Renewal** — `next_renewal_date` tracked; no auto-renewal charge job (Razorpay dormant anyway).
4. **Checkout/verify** — implemented but dormant until Razorpay keys configured.
5. **History UI** — events/payments stored; dedicated UI unverified.

## Proposed subscription plans (PLACEHOLDERS — owner approval required)

| Plan | annual_price (INR) | billing_interval | duration_days | trial_eligible | features (proposed text) |
|---|---|---|---|---|---|
| Starter | ₹______ | YEARLY | 365 | yes | core member/attendance/payments |
| Growth | ₹______ | YEARLY | 365 | yes | + classes, trainers, reports, branches |
| Pro | ₹______ | YEARLY | 365 | no | + PT, diet plans, inventory, priority support |

**Limit columns do NOT exist** — if quotas are required, needs V9 migration adding
`max_members`, `max_trainers`, `max_branches` + enforcement in `OrgContextService`/member creation.
Awaiting owner decision before any schema change or seed.
