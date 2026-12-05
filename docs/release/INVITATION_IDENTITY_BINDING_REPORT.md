# Secure Invitation Identity Binding — Implementation Report

Date: 2026-12-05 · Status: **implemented locally, all tests green — NOT deployed, NO production changes**

## 1. What changed

### Backend — `MemberInvitationController.java`
- **`redeem()`** now calls `enforceInviteEmailBinding()` after token/state validation and before any mutation:
  - Reads the invite's `invite_email`; if null/blank → legacy bearer-token fallback (documented temporary compatibility for pre-binding records).
  - Otherwise loads the MySQL `users` row for the authenticated uid and requires `email_verified=true` **and** case-insensitive email equality.
  - Unverified, missing, or mismatched → **403 "This invitation was issued for a different email address."** — checked before `inviteRepo.redeem()`, so no membership/member write occurs.
  - Applies to **both** member invites and staff/account invites (single enforcement point).
  - Email comes from the MySQL `users` row — **verified non-forgeable**: `users.email`/`email_verified` are written only by `FirebaseTokenFilter.syncUserFromToken` from verified Firebase token claims on every authenticated request; `PUT /api/me/profile` ignores client-supplied email. No endpoint accepts email or verification status from request bodies.
  - Existing org_owner/no-downgrade behavior untouched.
- **New `POST /api/member-invitations/preview`** (token in JSON body — bearer tokens never appear in URLs, access logs, proxies, or browser history) — authenticated-only (`orgContext.principal()`), returns only: `organization_name`, `member_name`, `invite_email`, `invite_role`, `status` (pending/redeemed/revoked/expired), `expires_at`. No tokens, hashes, encrypted values, internal IDs, or org internals. Invalid token → 404. Added to `RateLimitFilter` LIMITED paths alongside `/redeem`.
- New injected deps: `UserRepository`, `OrganizationRepository`.

### Frontend — `Login.jsx` (`MemberRedeem`, now exported) + `services/index.js`
- `memberInviteService.preview(token)` added (POST, token in body).
- Join page now shows: gym name, invited member name, invitation email, and the signed-in email.
- **Mismatch → amber warning + "Sign out and use the correct account" + Join disabled.**
- Non-pending preview (redeemed/revoked/expired) → notice + Join disabled.
- Empty `invite_email` (legacy) → Join allowed (matches backend fallback).
- Redeem still requires an explicit click; preview fetch never redeems.
- Preview failure degrades gracefully (token field still usable).

## 2. Tests — actual results

| Suite | Result |
|---|---|
| Backend `mvn clean test` | **302/302** (was 295; +7) — 0 failures |
| `MemberInvitationTest` | 33/33 — incl. matching email ✓, case-insensitive ✓, wrong email → 403 with exact message ✓, unverified/missing user → 403 ✓, null-email fallback ✓, preview fields/no-leak ✓, terminal states ✓ |
| Frontend Vitest | **222/222** (was 216; +6 `MemberRedeem` tests) — mismatch warning + disabled Join, case-insensitive match, legacy fallback, non-pending block, no-auto-redeem |
| ESLint | 0 errors (49 pre-existing warnings) |
| `vite build` | success |

## 3. Migration requirements

**None** — no schema changes. Uses existing `invite_email` column and `users.email_verified`.

## 4. Deployment notes

- Backend + frontend deploy together; no env vars required.
- After deploy, the preview endpoint activates; old links keep working.
- **Behavior change to communicate:** invite links now only redeem for the invited email (when set). Owners who tested links with their own account will now correctly get 403.

## 5. Production recovery — separate restricted operational procedure

One production member record was mis-linked to the organization owner's account during pre-fix invite testing (details held outside this repository — production identifiers, SQL, and account values are intentionally not committed here).

Recovery must be performed as a controlled owner-authorized procedure **after** this fix is deployed:

1. Back up the affected member record.
2. Clear the incorrect `user_id` association (verify it still points at the owner's uid first).
3. Create a fresh invitation for the member via the Members UI.
4. The member redeems with their own verified-email account — binding now enforces the match.
5. Optional hygiene: revoke older duplicate pending invitations for the same member.

No production SQL, record changes, or invitations were executed as part of this work.

## 6. Files changed

- `backend/.../memberinvite/MemberInvitationController.java`
- `backend/.../MemberInvitationTest.java`
- `frontend/src/pages/auth/Login.jsx`
- `frontend/src/lib/services/index.js`
- `frontend/src/pages/auth/__tests__/MemberRedeem.test.jsx` (new)

No commits, pushes, deploys, or production modifications were made.
