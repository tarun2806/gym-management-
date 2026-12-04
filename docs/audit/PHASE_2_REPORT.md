# Phase 2 Report — Vendor Dashboard & Activation-Key Onboarding

Date: 2026-12-04 · Scope: platform vendor console + owner activation-key lifecycle
Baseline: backend 113/113, frontend 113/113 (Phase 1)

## Verdict: 1 confirmed defect fixed, 1 test gap closed. Workflow verified end-to-end by code + tests.

## Step 1 — Discovery / gap analysis

Existing implementation was already substantial:

- `PlatformAdminController` (`/api/platform/**`): key create/list/revoke, org list/detail/suspend/reactivate, subscription plans, metrics — every method gated by `requirePlatformAdmin()` (DB `users.platform_admin` flag).
- `OwnerRegistrationController` (`/api/owner/**`): public `validate-key`, authenticated transactional `register` → org + `org_owner` membership + first branch + 14-day trial + atomic key consume.
- `OwnerActivationKey` (V5 migration): SHA-256 `key_hash` unique, `expires_at`, `redeemed_*`, `revoked_at` — raw key never persisted.
- Frontend: `/platform` layout guarded by `user.platformAdmin`; pages for metrics, orgs (search/status filter, detail modal, suspend/reactivate), plans, activation keys; owner onboarding wizard inside `Login.jsx` (key → account → details).

## Step 2 — Vendor access: VERIFIED

- Every `/api/platform/**` endpoint calls `requirePlatformAdmin()` → 403 unless `users.platform_admin = true`.
- `platform_admin` is only set by `FirebaseTokenFilter.promotePlatformAdminIfListed` from the server-side `PLATFORM_ADMIN_EMAILS` env allow-list, matched on the **verified** Firebase token email; it never demotes. No registration, activation-key, or client payload can set it (no endpoint writes `platform_admin`; `AdminController.setRole` rejects the role — tested in Phase 1).
- `/api/platform/**` sits in the authenticated security chain (not the public chain); unauthenticated → 401.
- Frontend `PlatformLayout` redirects non-platform users; this is cosmetic only — server enforces regardless.

## Step 3 — Activation-key lifecycle: VERIFIED + 1 fix

| Requirement | Status |
|---|---|
| Secure generation | ✅ `SecureRandom` 32 bytes → `gympro_own_<base64url>` |
| Secure storage | ✅ Only SHA-256 hash stored (`key_hash` UNIQUE); raw returned once |
| Expiration | ✅ 14-day TTL, enforced in `requireKey` + atomic redeem query |
| Revocation | ✅ `revoked_at`, enforced; redeemed keys can't be revoked (409) |
| Single-use | ✅ `redeemed_at`/`redeemed_by`, enforced |
| Atomic redemption | ✅ `@Modifying` conditional UPDATE (`redeemedAt IS NULL AND revokedAt IS NULL AND expiresAt > now`) — concurrent redeems: exactly one gets 1 row |
| Duplicate/concurrent protection | ✅ Tested (`concurrentRedemptionDeniedWhenUpdateAffectsZero`) |
| Clear errors | ✅ 400/404/409/410 with distinct messages |
| Audit | ✅ `platform.activation_key_created/revoked` in `system_logs` |

**P2-1 (fixed):** `listKeys` returned `redeemed`/`revoked` booleans while `ActivationKeys.jsx` consumed `redeemed_at`/`revoked_at` — status column always showed "Active", redemption history invisible, Revoke rendered on redeemed keys. Backend now returns `redeemed_at`/`revoked_at` (ISO or `""`)/`redeemed_by`; the table now shows the redeeming user. No schema change, no new migration.

## Step 4 — Owner onboarding: VERIFIED

`POST /api/owner/register` is `@Transactional`: key re-validated → slug uniqueness → atomic `redeem()` → org (`subscription_tier="free"`, server-set) → `org_owner` membership → first branch → `createTrial`. Any failure rolls back **everything including the redemption** — no partial orgs. Identity is the Firebase UID throughout; `validate-key` is public but reveals only `valid`+`label`. Repeat redemption → 409. Tests: `OwnerRegistrationTest` 9/9 (valid/invalid/expired/revoked/redeemed key, full provisioning, concurrent redeem, missing fields, duplicate slug).

## Step 5 — Vendor dashboard: VERIFIED + minor completion

Metrics cards, org list w/ search+status filter+detail modal+suspend/reactivate, plans CRUD, key generate/revoke — all via authorized APIs; loading/empty/error states present; responsive Tailwind layout. Added `redeemed_by` display under the redeemed date (redemption history requirement).

## Step 6 — Tests (executed)

New `PlatformAdminAccessTest` (5 tests): owner denied on all vendor endpoints (403 ×5), unauthenticated 401, admin key create stores hash-only + 14-day expiry, revoke-redeemed 409, list contract exposes no hash/raw key.

| Suite | Phase 1 | Phase 2 |
|---|---|---|
| Backend `mvn test` | 113/113 | **118/118 PASS** |
| Frontend `vitest` | 113/113 | **113/113 PASS** |
| Playwright | 67/67 (prior) | Not re-run — UI change is a table-cell display only; recommend re-run before release |

## Files changed

- `backend/.../platform/PlatformAdminController.java` — `listKeys` response contract fix
- `backend/.../PlatformAdminAccessTest.java` — **new**, 5 tests
- `frontend/src/pages/platform/ActivationKeys.jsx` — redeemed-by display
- `docs/audit/DEFECT_REGISTER.md`, this report

**No database migrations.** No secrets touched.

## Remaining risks / dependencies

- **R1**: `PLATFORM_ADMIN_EMAILS` must be set in Render env for any vendor login to work — production dependency, unchanged.
- **R2**: Key TTL fixed at 14 days (`KEY_TTL_DAYS`) — configurable per-key expiry not implemented (acceptable; document if vendors need custom TTL).
- **R3**: `validate-key` is public and returns the key `label` — minor info disclosure by design (label is vendor-chosen, e.g. customer name); acceptable.
- **R4**: Playwright not re-run (display-only frontend change).

## Git status

Uncommitted working-tree changes only. **No commit/push/deploy** — awaiting approval.
