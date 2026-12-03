# Member & Membership Workflows — Phase 5C/5D

## Member entity (`Member`)

Org+branch scoped; fields: name, email, phone, membershipType, status (Active/Inactive),
joinDate, lastVisit, trainerId, planId/planName, startDate, expiryDate, userId (Firebase link).

## Implemented workflows (verified)

- **Registration paths**: staff-created (`POST /api/members`) or invite → self-register (`/api/member-invitations/redeem`). Duplicate handling via unique constraints + invite flow.
- **List/search/filter**: `GET /api/members`, `/api/members/active` — org/branch scoped via `OrgContextService`.
- **Profile/edit**: `GET/PUT /api/members/{id}` — role-gated; cross-org blocked by tenant checks.
- **Activation/deactivation**: `status` field Active/Inactive; `MembershipExpiryScheduler` (`@Scheduled` daily midnight) sets expired memberships → Inactive.
- **Membership assignment**: planId + startDate + expiryDate on Member; `MembershipPlan` entity (name, price, duration, features, status) managed via `/api/membership-plans`.
- **Expiry**: date-driven — `expiryDate` past → scheduler marks Inactive. No grace period (not invented).
- **Member self-service**: `/api/me/member`, `/api/me/memberships`, attendance/payments/invoices/classes views.

## Gaps / business decisions needed

1. **Renewal** — no explicit "renew membership" endpoint; renewal = update expiryDate. Works via edit; dedicated UX/endpoint optional.
2. **Cancellation/refund/grace period** — NOT implemented; no rules exist. Needs owner policy.
3. **Membership history** — no dedicated history table; state is current-row only.
4. **Expiry notifications** — scheduler flips status; member-facing expiry alert not confirmed.
5. **Trainer-member assignment** — `trainerId` field exists; assignment UI flow unverified.

## Isolation guarantees (tested)

`ControllerBranchIsolationTest` (21), `RepositoryIsolationTest` (2), `MemberControllerAuthzTest` (6) — cross-org/cross-branch denied server-side.
