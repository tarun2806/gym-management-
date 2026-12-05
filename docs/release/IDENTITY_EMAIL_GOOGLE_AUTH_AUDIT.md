# Google Sign-In, Email Identity & Role-Routing Audit — Round 19

Date: 2026-12-05 · Companion to `IDENTITY_EMAIL_ROLE_ROUTING_AUDIT.md` (same investigation, auth-lifecycle focus) · Verdict: **FIXED**

## Authentication lifecycle trace

1. **Popup initiation** — `signInWithPopup(auth, GoogleAuthProvider)` on the Login page; popup-blocked/closed errors already mapped via `authError()`.
2. **Firebase auth** — `signInWithPopup` resolves `result.user`; `onAuthStateChanged` also fires (this was a duplicate-work source).
3. **Redirect flow** — not used (popup only); `getRedirectResult()` not applicable.
4. **ID token** — `api()` calls `auth.currentUser.getIdToken()` fresh per request; focus-based `getIdTokenResult(true)` refresh retained with 5-min throttle.
5. **Backend verification** — `FirebaseTokenFilter` verifies the Firebase ID token server-side; `syncUserFromToken` mirrors email/verification and promotes `platform_admin` from `PLATFORM_ADMIN_EMAILS`. Frontend claims are never trusted.
6. **Profile/role resolution** — `GET /api/me/profile` returns `platform_admin`, highest-privilege `role`, per-org `memberships`.
7. **Org context** — `OrganizationContext` loads `/api/me/memberships` + `/api/organizations`; platform admins intentionally get `currentOrganization = null` until they explicitly pick an org.
8. **Routing** — `RoleHome` → `resolveHomeTarget()`.

## Where the loading state stalled

The stall was **post-popup, pre-navigation**: `signInWithGoogle()` awaited (a) profile PUT up to 20s, (b) `mapUser()` = reload + profile GET with a second retry attempt up to 40s, while (c) `onAuthStateChanged` concurrently ran a second `mapUser()`. On a cold Render backend each `api()` call can burn its full 20s `AbortSignal.timeout`, producing ~60s of spinner with duplicate requests — perceived as "sign-in keeps loading". There was no indefinite spinner bug per se; the bound was simply too large and duplicated.

## Fixes

- `mapUser` deduplicated per Firebase uid — auth-state events and explicit login share one in-flight resolution.
- Profile fetch reduced to **one** bounded attempt (20s cap already in `api()`); failure → `profileError` flag instead of silent member default.
- Google profile-PUT no longer blocks identity mapping.
- `login()` reuses the single `mapUser` result for disabled/unverified decisions (was: separate profile GET + second GET inside mapUser).
- New `refreshProfile()` + `ServiceUnavailable` retry screen closes the loop when the backend recovers.
- `api()` now classifies network/timeout failures as `ApiError(0)` so "server unreachable" is distinguishable from 401/403/500 everywhere.

## Account switching & session isolation

- Org/branch localStorage keys are uid-scoped (`gympro:org:{uid}`) — no cross-account leakage by construction.
- `OrganizationContext` now hard-resets tenant state when `user.id` changes and on logout.
- `MemberPortal` refetches on `user.id` change — previous account's member data cannot persist.
- Logout calls Firebase `signOut` + clears user state + `clearCache()`.

## Expected identity outcomes (verified)

| Account | Backend truth (prod, read-only) | Route |
|---|---|---|
| `tarunshiva28@gmail.com` | `platform_admin=true`, no memberships | `/platform` |
| `heytarun.dev@gmail.com` | `org_owner` membership, power fitness | org dashboard |
| gym member (invite-redeemed) | `member` org_membership + linked Member row | Member Portal |

Degraded profile → `unavailable` state, never member. Missing membership → Member Portal's explicit "no gym membership is linked" message (members must redeem an invite to get both the membership row and Member record — verified in `MemberInvitationController`).

## Test evidence

Vitest **213/213**: AuthContext (admin mapping, concurrent-event dedup = exactly 1 profile fetch, profileError flag, refreshProfile recovery, disabled sign-out), homeRouting matrix (admin/owner/member/missing-membership/degraded), api error classes, OrganizationContext A→B isolation + logout reset, MemberPortal 0/401/403/404/5xx messages. Backend **287/287** unchanged.

## Blockers / limitations

- Real Google popup flow not e2e-tested (no Firebase test credentials); logic covered by unit tests with mocked `firebase/auth`.
- Render cold starts remain an infra latency source; the app now fails fast and explicitly instead of stalling.
