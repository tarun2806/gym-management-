# Platform Administrator Access Recovery — tarunshiva28@gmail.com

Date: 2025 (Round 16 follow-up to Round 15 acceptance testing)
Status: **ROOT CAUSE CONFIRMED — recovery pending owner action on Render**

## Symptom

The account signs in via Firebase successfully but lands on the Member Portal
("No gym membership is linked to your account yet") instead of the GymPro
Platform Administration dashboard.

## Investigation results (read-only production inspection)

| Check | Result |
|---|---|
| Backend `/api/health` | **UP** — 200 OK (previously unreachable during Round 15; Render service recovered) |
| Frontend `gympro-taupe.vercel.app` | UP — 200 OK |
| Firebase account | Exists — user successfully authenticates (uid `fwasSWpAwPdJrdnXIiDWJdverW13`) |
| MySQL `users` row (production TiDB) | **Exists** — `email=tarunshiva28@gmail.com`, `email_verified=true`, `status=active`, **`platform_admin=false`** |
| `PLATFORM_ADMIN_EMAILS` on Render | **Cannot verify — no Render access. Inferred UNSET or missing this email** (see reasoning below) |

## Root cause

`users.platform_admin = false` in production. The bootstrap mechanism is working
as designed but has nothing to match against:

1. `FirebaseTokenFilter.promotePlatformAdminIfListed` runs on **every**
   authenticated request and compares the verified Firebase token email against
   the `PLATFORM_ADMIN_EMAILS` environment variable. On match it sets
   `users.platform_admin = true`.
2. `MeController.maybePromotePlatformAdmin` performs the same check on
   `PUT /api/me/profile` (signup / first-login provisioning).

Because the flag is still `false` after successful logins, the env var on Render
is either unset or does not include `tarunshiva28@gmail.com`. Local
`backend/.env` does **not** contain `PLATFORM_ADMIN_EMAILS` (verified — names
only, no values printed).

This is **not** an `org_owner`/membership problem — platform admin is a
platform-level flag independent of organization membership, and none is needed.

## Bootstrap semantics (verified in source)

- **Promote-only**: once `platform_admin=true`, neither path ever demotes.
- Removing the email from `PLATFORM_ADMIN_EMAILS` **does not revoke** access —
  the DB flag persists. Revocation requires a manual DB update.
- Matching is `equalsIgnoreCase` on the trimmed token email; comma-separated list.
- Match is on the **verified Firebase token email claim**, not a client-supplied
  value — spoofing via request body is impossible (`/me/profile` upsert ignores
  client email and uses the principal's token email).
- No email-verification precondition is required for promotion (the token email
  claim is authoritative); this account's `email_verified=true` anyway.
- **Restart/redeploy required**: Render applies env changes by restarting the
  service; `System.getenv` is read per-request so no code change is needed.

## Proposed recovery operation (AWAITING APPROVAL — not yet executed)

**Render dashboard → gympro-backend service → Environment:**

```
PLATFORM_ADMIN_EMAILS=tarunshiva28@gmail.com
```

- If `PLATFORM_ADMIN_EMAILS` already exists with other emails, **append**:
  `existing1@x.com,existing2@x.com,tarunshiva28@gmail.com` — do not overwrite.
- Save → Render automatically redeploys/restarts the service.
- Next authenticated request (any API call after login) flips
  `users.platform_admin` to `true` — **no SQL required**.
- `/api/me/profile` then returns `platform_admin: true` → `AuthContext` sets
  `role="platform_admin"` → `RoleHome` redirects to `/platform`.

**Rollback**: restore previous env value and redeploy. Note the DB flag remains
`true` (promote-only); full revocation would require
`UPDATE users SET platform_admin=0 WHERE id='fwasSWpAwPdJrdnXIiDWJdverW13'`.

## Verification plan (after env change + redeploy)

1. Sign in as `tarunshiva28@gmail.com` → lands on Platform Administration.
2. `GET /api/me/profile` returns `platform_admin: true` (verify via UI/network,
   do not record tokens).
3. Confirm a normal member account still cannot reach `/api/admin/*` endpoints
   (covered by `PlatformAdminAccessTest` — 5/5 pass).
4. Confirm no organization membership was created or modified.

## Tests executed

| Suite | Result |
|---|---|
| `PlatformAdminAccessTest` | 5/5 PASS |
| `AdminRoleEscalationTest` | 20/20 PASS |
| `CrossTenantReferenceTest` | 14/14 PASS |
| Frontend `permissions.test.js` | 26/26 PASS |

## Regression coverage gap (documented, not a defect)

The env-var promotion path itself has no automated test — `System.getenv`
cannot be stubbed cleanly in unit tests, and the logic is a 6-line private
helper duplicated in two places. Existing tests cover the *authorization*
side (who can/cannot reach platform-admin endpoints). Acceptable risk given
the promote-only semantics; noted for a future refactor.

## Blocked checks

- Render env var contents — no Render API/dashboard access. Owner must confirm
  whether `PLATFORM_ADMIN_EMAILS` exists and its current value before editing.
- Post-change login verification — requires the owner to sign in after redeploy.

## Files changed

- `docs/release/PLATFORM_ADMIN_ACCESS_RECOVERY.md` (this document)
