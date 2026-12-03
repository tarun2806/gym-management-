# Business Decisions Required — Phase 5

Items needing **owner approval** before implementation. Nothing below has been actioned.

## 1. Subscription plans (BLOCKS prod subscriptions)
Prod `subscription_plans` is empty. Proposal in SUBSCRIPTION_WORKFLOWS.md uses placeholders.
Needed: plan names, annual prices (INR), trial eligibility, feature descriptions.
**Decision:** approve/edit plan tiers → I insert via platform admin API (not raw SQL).

## 2. Plan limits/quotas (BLOCKS enforcement feature)
`SubscriptionPlan` has no member/trainer/branch limit columns. Options:
- A) Add V9 migration with `max_members`, `max_trainers`, `max_branches` + enforce in `OrgContextService`/member creation (recommended if tiers should differ)
- B) Keep binary entitlement only (all plans same limits)
**Decision required:** which option + limit values per plan.

## 3. Membership lifecycle policies
- Renewal: dedicated endpoint/UX vs edit-expiry-date only?
- Grace period after expiry before Inactive? (currently: immediate at midnight)
- Cancellation/refund rules for memberships?
- Proration for plan changes?

## 4. Payments
- Razorpay: test-mode keys first? Live keys? Which plans/features gated behind payment?
- Offline payment recording sufficient for launch, or gateway required?
- Invoice numbering/tax (GST?) requirements?

## 5. Notifications/email
- SMTP provider: Gmail app-password OK, or dedicated service (SES/SendGrid)?
- Which events must email vs in-app only?

## 6. Data & migration
- Seed demo org/member data in prod for testing, or keep prod clean until real onboarding?
- Legacy `server/` Express directory: delete in cleanup commit?

## 7. Trial policy
- `trial_eligible` exists per plan; trial length currently `duration_days`-driven — confirm trial days per plan (e.g., 14-day trial?).

## Non-decisions (already implemented, no input needed)
RBAC roles, tenant isolation, attendance, classes/bookings, inventory, reports — all working as designed.
