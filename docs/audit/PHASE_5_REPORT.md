# Phase 5 Report — Gym Operations: Plans, Payments, Attendance, Dashboards

## 1. Executive summary

The core operations module (membership plans, payments, attendance, dashboard
aggregates) already existed and was largely sound. Phase 5 audited it against
the Phase 5 requirements and hardened the weak points:

- **Payments**: client-supplied `status` was stored verbatim (any string);
  `member_id` was never validated against the organization; there were no
  payment-method / transaction-reference / recorded-by fields. All fixed.
- **Attendance**: check-in did not verify the member's active status —
  inactive members could be checked in. Fixed.
- **Plans**: model was minimal (name/price/duration/features/status). Added
  `description`, `currency`, `billing_type` (V10, additive).
- **Dashboard**: added `expired_members`, `expiring_soon`, `pending_payments`
  aggregates (org- and branch-scoped, finance-gated where applicable).

No rebuilds, no new frameworks, no destructive changes.

## 2–3. Existing implementation inspected / already present

| Feature | Status before Phase 5 |
|---|---|
| Plan CRUD (`/api/membership-plans`) | ✅ owner/admin only, org-scoped, cross-org IDOR-safe |
| Payment list/get/create/status (`/api/payments`) | ✅ finance-gated reads, branch-scoped |
| Razorpay gateway (`PaymentGatewayController`, 237 LOC) | ✅ order/verify/webhook with signature checks |
| Attendance check-in/out, daily list, history | ✅ duplicate-open-session guard, branch pinning |
| Dashboard aggregates | ✅ server-side counts, finance-gated revenue |
| Invoices, expenses, payroll, inventory, classes, PT | ✅ all org/branch-scoped via `require*` gates |
| Frontend pages | ✅ MembershipPlans (493 LOC), Payments, Attendance, Dashboard all functional |

## 4. New features implemented

- Payment `payment_method` whitelist: `cash|upi|card|bank_transfer|online|other`
- Payment `transaction_ref` and `recorded_by` (actor UID) persistence
- Server-side member↔org validation on payment creation
- Payment status whitelist enforced on create **and** update
- Plan `description` / `currency` / `billing_type` fields
- Dashboard `expired_members`, `expiring_soon` (30-day window), `pending_payments`
- Attendance rejects check-in for non-`Active` members (409)
- Payments UI: method selector + transaction-ref input + method display

## 5. Files changed

**Backend**
- `model/Payment.java` — +paymentMethod, transactionRef, recordedBy
- `model/MembershipPlan.java` — +description, currency, billingType
- `payments/PaymentController.java` — member validation, status/method
  whitelists, new field persistence, MemberRepository dependency
- `plans/MembershipPlanController.java` — accept new plan attributes
- `attendance/AttendanceController.java` — active-member check-in gate
- `dashboard/DashboardController.java` — expiry + pending-payment aggregates
- `db/migration/V10__payments_plans_hardening.sql` — additive columns only
- `test/.../Phase5OperationsTest.java` — new, 10 tests
- `test/.../ControllerBranchIsolationTest.java` — ctor updates for new dep

**Frontend**
- `pages/payments/Payments.jsx` — method/ref fields, method display

## 6. API endpoints

No new endpoints. Changed contracts:
- `POST /api/payments` — now rejects invalid `status`/`payment_method`,
  rejects `member_id` not in the org (400), accepts `payment_method`,
  `transaction_ref`; persists `recorded_by`.
- `POST /api/membership-plans`, `PUT /api/membership-plans/{id}` — accept
  `description`, `currency`, `billing_type`.
- `GET /api/dashboard` — response adds `expired_members`, `expiring_soon`,
  `pending_payments` (latter only for finance roles).
- `POST /api/attendance/check-in` — 409 when member status ≠ Active.

## 7. Database migrations

**V10** — additive only, all nullable or defaulted:
- `payments`: +`payment_method` VARCHAR(30), +`transaction_ref` VARCHAR(100),
  +`recorded_by` VARCHAR(36)
- `membership_plans`: +`description` TEXT, +`currency` VARCHAR(10) DEFAULT 'INR',
  +`billing_type` VARCHAR(20) DEFAULT 'one_time'

Validated: Flyway applied V10 on `gympro_it`; Hibernate `ddl-auto=validate`
passed in `PublicApiSecurityTest` context. Rollback: drop the six columns;
no data migration needed.

## 8–11. Data models / lifecycles

- **Plan**: org-owned; price is `BigDecimal` (no floats); edits don't rewrite
  historical payments (payments store `plan_name`/`plan_id` snapshot fields).
  Member subscriptions remain on `Member.plan_id/plan_name/start_date/
  expiry_date` — purchase-time values preserved.
- **Subscription lifecycle**: member `expiry_date` drives status; dashboard
  surfaces expired/expiring. No auto-delete; history preserved.
- **Payment**: immutable ledger rows; corrections via `PATCH /{id}/status`
  (owner/admin only, whitelisted transitions incl. `refunded`). Gateway
  payments verified by Razorpay signature before success — frontend redirect
  is never trusted.
- **Attendance**: open-session-per-day duplicate guard, check-out endpoint,
  branch-pinned writes, member-org validation, active-status gate.

## 12. Dashboard data sources

All aggregates are SQL-side via repositories, org-scoped, branch-filtered
for pinned memberships. Revenue + `pending_payments` only for FINANCE_ROLES.
Frontend already renders `attendance_today`, `monthly_revenue`, and computes
expiring memberships from member data; new fields are additive.

## 13. Permission matrix (Phase 5 relevant rows)

| Capability | owner | admin | branch_mgr | staff | trainer | member |
|---|---|---|---|---|---|---|
| Plan CRUD | ✅ | ✅ | – | – | – | – |
| Payment read | ✅ | ✅ | ✅* | – | – | – |
| Payment create | ✅ | ✅ | ✅ | ✅ | – | – |
| Payment status change | ✅ | ✅ | – | – | – | – |
| Attendance check-in/out | ✅ | ✅ | ✅ | ✅ | ✅ | – |
| Attendance read | ✅ | ✅ | ✅ | ✅ | ✅ | own only |
| Dashboard | ✅ | ✅ | ✅ | ✅ | ✅ | own portal |

*branch-scoped to assigned branch.

## 14. Tenant/branch isolation review

- Payment create: `resolveBranchId` pins branch-scoped roles; foreign
  `member_id` rejected; reads filter `organizationId` + `canSeeBranch`.
- Attendance: member must belong to `X-Org-Id`; writes pinned; reads scoped.
- Plans: every query/mutation filters `organizationId`.
- Dashboard: all counts branch-aware; no cross-tenant paths.

## 15–16. Test commands and results

```
cd backend && mvn clean test        → Tests run: 151, Failures: 0, Errors: 0
cd frontend && npx vitest run       → 113/113 passed (6 files)
npx eslint (changed file)          → 0 errors (2 pre-existing warnings)
```

New `Phase5OperationsTest` (10 tests): invalid status/method rejected,
foreign-org member rejected, method/ref/actor persisted, bogus status
transition rejected, inactive-member check-in rejected, foreign member
check-in 404, active check-in succeeds with branch pinning, plan new
attributes persisted, member-role plan creation 403.

**Playwright**: not re-run this phase (frontend change is additive form
fields). Recommend a pass before release; last verified 67/67.

## 17. Known limitations

- **No standalone Subscription entity** — subscriptions are member fields
  (`plan_id`, `start_date`, `expiry_date`); renewal = updating those fields.
  Adequate for current product scope; a normalized subscription table would
  be needed for multi-plan history per member.
- **Idempotency**: payment creation has no client idempotency key — a retry
  can double-record. Mitigated by `transaction_ref` uniqueness being
  unenforced; recommend adding a unique constraint or idempotency key later.
- **No payment gateway changes** — Razorpay flow untouched; offline methods
  only were extended.
- **Attendance timezone** uses server local time (`LocalDateTime.now()`);
  org timezone configuration does not exist yet.
- **Plan UI** does not yet expose description/currency/billing_type inputs
  (API-ready; UI follow-up).
- **Branch availability per plan** not modeled (plans are org-wide).

## 18. Configuration requirements

None new. V10 is self-contained. Razorpay/SMTP/`PLATFORM_ADMIN_EMAILS`
requirements unchanged from prior phases.

## 19. Manual verification steps

1. Apply V10 on staging; confirm `payments`/`membership_plans` columns exist.
2. Record a UPI payment with a transaction ref; verify it persists and shows
   method in the table.
3. Attempt payment with `status: " hacked"` via API → expect 400.
4. Check in an Inactive member → expect 409.
5. Dashboard: verify `expired_members`/`expiring_soon`/`pending_payments`
   appear for owner, hidden revenue for staff.

## 20. Remaining risks / recommendations

- Add payment idempotency key (client-generated UUID + unique index) before
  enabling online retry flows.
- Normalize subscriptions into their own table when multi-plan history is
  required.
- Add org timezone setting and use it for attendance day boundaries.
- Phase 4 carry-overs still open: SMTP unconfigured, last-owner check not
  lock-backed, staff-invite UI form absent, Playwright re-run pending.

**Status: ready for staging verification after owner review. No commit,
push, merge or deploy performed.**
