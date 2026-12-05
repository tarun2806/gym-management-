# Organization Owner Activation — Diagnostic Report

Date: Round 16 follow-up
Account: `heytarun.dev@gmail.com` (org owner) / `tarunshiva28@gmail.com` (platform admin)
Status: **NO PROVISIONING DEFECT — production records are complete and correct. Symptom is stale frontend context.**

## Verdict up front

The activation **succeeded completely**. The organization, branch, owner
membership, trial subscription, and key redemption all exist in production.
The "No gym membership is linked to your account yet" message is the
**Member Portal's member-record lookup failing** — it appears only when the
router sends the user to `MemberPortal`, which happens when the org context
fails to resolve a management role (typically a stale session or a transient
backend failure during context load).

## Production evidence (read-only TiDB inspection)

### User

| Field | Value |
|---|---|
| users.id (Firebase UID) | `59fO9uFENnhONsqlCtAnggkmL9K2` |
| email | `heytarun.dev@gmail.com` |
| email_verified | `true` |
| platform_admin | `false` ✓ (correct — owner, not vendor admin) |
| status | `active` |

### Organization (created by activation)

| Field | Value |
|---|---|
| organizations.id | `a497ae22-664e-4be2-97df-e0b67f3c1b40` |
| name / slug | `power fitness` / `power-fitness` |
| owner_id | `59fO9uFENnhONsqlCtAnggkmL9K2` ✓ |
| status | `active` |

### Membership

| Field | Value |
|---|---|
| organization_memberships.id | `59fO…:a497ae22…` |
| role | **`org_owner`** ✓ |
| status | **`active`** ✓ |
| branch_id | `null` (owner membership is org-scoped; branch exists separately) |

### Branch

`7b1764cc-…` — "power fitness kr puram", org `a497ae22…`, status `active` ✓

### Subscription

`organization_subscriptions` row: status `TRIALING`, trial window created at
registration ✓ (14-day trial provisioned atomically)

### Activation key

| Key id | Label | redeemed_by | redeemed_at |
|---|---|---|---|
| `34185998-…` | "Power Fitness" | `59fO…` (heytarun.dev) | redeemed ✓ |
| `5bc2c932-…` | — | — | revoked unused (earlier test key) |

**Every artifact of a successful redemption exists. Nothing partially failed.**

## Why the user saw the Member Portal message

Message source: `MemberPortal.jsx` calls `memberPortalService.member()` →
`GET` member-self endpoint → `MemberSelfController.myMember()` looks up a gym
`Member` record by user id → heytarun.dev has **no Member record** (they are an
org owner, not a gym member) → 404 "no linked member record" → the portal
renders "No gym membership is linked to your account yet."

The user only reaches `MemberPortal` when `RoleHome` resolves a non-management
role, i.e. `resolveOrgRole(memberships, currentOrganization?.id, …)` returned
null. With correct DB state that happens only when the **frontend org context
failed to load**:

- `OrganizationContext.load()` fetches `/api/me/memberships` then
  `/api/organizations`; **any error → `resetTenantState()`** → empty
  memberships → `role=null` → `MemberPortal`.
- The Round 15 audit found the Render backend **HTTP-unreachable for >90s**
  during that window. A login/context-load during the outage produces exactly
  this state, and the membership-refresh-on-focus only updates memberships —
  it does not re-run org selection or recover `currentOrganization`.
- Alternatively the user viewed the portal **before** redeeming the key
  (account created 2026-12-03, org activated 2026-12-05) and the report is stale.

## Permanent business rule — already implemented and proven

`OwnerRegistrationController.register` (`POST /api/owner/register`) already
implements the required rule atomically in one `@Transactional`:

1. Firebase-authenticated principal (verified UID) — `orgContext.principal()`
2. Key validated by SHA-256 hash; revoked/expired/redeemed rejected (404/410/409)
3. Atomic conditional `redeem()` update — concurrent double-redemption → 409
4. Org created server-side (slug conflict → 409, `subscriptionTier="free"` —
   never client-supplied)
5. `organization_memberships` row: `role="org_owner"`, `status="active"`,
   id `uid:orgId` — role is hardcoded backend-side, never client input
6. Initial branch + 14-day trial subscription in the same transaction
7. Any failure rolls back org + membership + branch + key + trial together

No email/UID/org hardcoding anywhere. This exact flow produced the "power
fitness" org — **the permanent rule works**.

## Regression coverage — existing, all passing

`OwnerRegistrationTest` — **9/9 PASS** (run this session): covers successful
activation → org + owner membership + branch + trial + key consumption,
invalid/expired/revoked/already-redeemed keys, slug conflicts, and
unauthenticated rejection.
`PlatformAdminAccessTest` 5/5, `AdminRoleEscalationTest` 20/20,
`CrossTenantReferenceTest` 14/14 — authorization boundaries intact.

## Proposed recovery — NO database changes required

The records are already correct. Minimal recovery is client-side only:

1. User logs out and logs back in (or hard-refresh) **now that the backend is
   healthy** — context reload will find the active `org_owner` membership and
   route to the owner dashboard.
2. If it still shows the portal after a fresh login, capture the browser
   network responses for `/api/me/memberships` and `/api/organizations`
   (statuses only, no tokens) — that would indicate a live API failure worth
   a defect ticket.

**No SQL, no new org, no new key, no role assignment needed or proposed.**

## Secondary observations (non-blocking, no action taken)

- `MemberPortal`'s empty-state copy ("Ask your gym for an invitation token")
  is misleading for management users who land there via a context failure —
  a future UX fix could show "sign in again / contact support" for non-member
  roles. Not a security issue.
- `OrganizationContext` membership refresh on window-focus does not re-run
  org selection; a context-load failure leaves a stale empty state until
  reload. Candidate P3 hardening, not required for recovery.
- Membership `branch_id` is null for org owners — consistent with design
  (org-scoped role); branch assignment happens for staff/trainer/member roles.

## Blocked checks

- Live authenticated verification of `/api/me/memberships` and
  `/api/organizations` for this user — requires the user's Firebase session;
  owner should confirm after re-login.
- Whether the user saw the message before or after redemption — needs user input.

## Files changed

- `docs/release/ORGANIZATION_OWNER_ACTIVATION_DIAGNOSTIC.md` (this document)
