# Phase I Report — Staging Integration & Security Testing

Date: 2026-12-04. Environment: staging backend `localhost:8091`
(profile `staging`), TiDB `gympro_staging`, Firebase `gympro-staging-89d71`,
synthetic accounts only (`phasei-*@gympro-staging.dev`).

## A. Environment

| Component | Status | Evidence |
|---|---|---|
| Backend :8091 | ✅ running | `GET /api/health` → `{"status":"ok"}` |
| Flyway | ✅ V11 applied | user-verified; migrations ran on empty staging schema |
| Hibernate validate | ✅ | app started clean |
| Firebase Admin (staging) | ✅ | ID tokens from `gympro-staging-89d71` verify; projectId logged at init |
| TiDB staging | ✅ | JDBC connect + reads/writes via app; prod account denied (user-verified) |
| Frontend staging config | ✅ | `frontend/.env.staging` created (gitignored), `vite --mode staging` serves staging project + `:8091` API |

## B. Authentication — all verified live

| Test | Result |
|---|---|
| New registration (Identity Toolkit signUp) | ✅ 5 synthetic accounts created |
| Login (signInWithPassword) | ✅ ID tokens minted for all personas |
| Wrong password | ✅ `INVALID_LOGIN_CREDENTIALS` |
| Missing token → `/api/me` | ✅ 401 `{"message":"unauthorized"}` |
| Malformed token | ✅ 401 |
| Tampered token (last char flipped) | ✅ 401 |
| Valid token → `/api/me` | ✅ 200, uid/email from verified claims |
| Expired token | ⚠️ not executed — cannot mint expired tokens; `verifyIdToken` rejects exp claim (unit-covered) |
| Logout | n/a server-side — stateless Bearer; client `signOut` clears session |

## C. Authorization — verified live

| Test | Result |
|---|---|
| Non-admin → `POST /api/platform/activation-keys` | ✅ 403 |
| staff → `GET /api/admin/users` | ✅ 403 |
| staff → `GET /api/payroll` (finance) | ✅ 403 |
| member-role → `GET /api/members` (backoffice) | ✅ 403 |
| memberA (no memberships) → org data | ✅ 403 |

## D. Tenant isolation — verified live (Gym A `9f6fa48f…` vs Gym B `d5eca9dd…`)

| Test | Result |
|---|---|
| ownerA `GET /api/members` with `X-Org-Id=B` | ✅ 403 |
| ownerA member list under own org | ✅ only Alice (Gym A) |
| ownerA `GET/PUT /api/members/{BobB}` under org A | ✅ 404 (org filter) |
| ownerA `DELETE` foreign member | ✅ 400 rejected; Bob verified intact via ownerB |
| ownerA payments/attendance `X-Org-Id=B` | ✅ 403 |
| Payment with foreign `member_id` | ✅ 400 "member does not belong" |
| Check-in foreign member under org A | ✅ 404 |
| Dashboard `/api/dashboard` org A | ✅ org-scoped stats only |

## E. Multi-org same-UID — verified live

`staffA` holds **staff** (branch-scoped) in Gym A and **member** in Gym B:
- `X-Org-Id=A` → members list 200 (own branch only)
- `X-Org-Id=B` → members list 403 (member role correctly denied backoffice)
- Redeemed invite replay → 409 (single-use enforced)

## F. Functional integration — verified live

| Workflow | Result |
|---|---|
| Platform admin issues activation keys | ✅ 2 keys, raw shown once, hash stored |
| Owner onboarding (key → org+branch+owner+14d trial) | ✅ both gyms, atomic 200 |
| Membership plan create (currency/billing_type) | ✅ 200 |
| Payment create | ✅ 200 with `recorded_by`, method, idem key |
| Payment idempotent replay (same key+payload) | ✅ same payment id returned |
| Same key + different payload | ✅ 409 conflict |
| Invalid payment status / member foreign | ✅ 400 |
| Attendance check-in | ✅ 200, `check_in` org-local (16:17 IST vs 10:47 UTC — timezone correct) |
| Duplicate check-in same day | ✅ 409 |
| Staff invite → copy link → redeem | ✅ role=staff + branch scope assigned |
| Invite replay after redeem | ✅ 409 |
| `email_sent` without SMTP | ✅ `false` — truthful, link still works |
| Org timezone PUT (IANA) | ✅ New_York saved; invalid tz → 400; restored Kolkata |
| Dashboard aggregates | ✅ members/attendance/revenue correct |
| Notifications list | ✅ 200 `[]` |
| Member self-service `/api/me/*` | ✅ profile/memberships/preferences endpoints live |
| Razorpay | ⛔ BLOCKED — no test keys in staging env |
| SMTP delivery | ⛔ BLOCKED — `SPRING_MAIL_*` unset (expected `email_sent=false`) |

## G. Frontend integration

- `frontend/.env.staging` created with staging Firebase web config +
  `VITE_API_BASE_URL=http://localhost:8091` (gitignored — public config only).
- `npm run dev -- --mode staging` serves the app with
  `gympro-staging-89d71` project id confirmed in served module.
- Production `.env` untouched (still points at prod project/:8090).
- Full browser login not executed — API-level auth chain already proven;
  UI smoke test available on request.

## H. Automated tests (executed)

| Suite | Result |
|---|---|
| Backend `mvn clean test` | **172/172** (suite grew since Phase 12 — incl. new `FirebaseAuthProviderTest`, `config/` tests from user's staging work) |
| Vitest | **113/113** |
| ESLint | 0 errors / 51 pre-existing warnings |
| Production build | success, no sourcemaps |
| Playwright | not re-run — 39 pass / 28 skipped stands; `E2E_*` creds still unset |

## I. Security findings

| Sev | Finding | Location | Status |
|---|---|---|---|
| — | None new | — | Prior audits (Phases 4–10) hold; live tests confirm enforcement |
| Info | Platform admin bootstrap required manual `UPDATE users SET platform_admin=1` — `PLATFORM_ADMIN_EMAILS` unset on staging | ops note | Documented; set env var for production |
| Info | `invite_link`/`APP_BASE_URL` shows `localhost:5173` — correct for local staging; set real URL when deploying | `OwnerRegistrationController`/mail templates | Config, not defect |

## J. Phase A — FirebaseAuthProvider

Already corrected (uncommitted user change verified): single
`Profiles.of("production","staging")` fail-closed check, init-once via
`FirebaseApp.getApps().isEmpty()`, credential order json→path→ADC
preserved, `verify()` fails closed when uninitialized. No redundant
conditions remain; no change made by me.

## Final verdict: **PASS WITH WARNINGS**

Core staging integration verified end-to-end with real Firebase tokens
against real staging TiDB: auth, authorization, tenant isolation,
multi-org role separation, onboarding, payments+idempotency, attendance,
invites, timezone, dashboard — all PASS live. Warnings: Razorpay and SMTP
unverified (credentials absent — expected `email_sent=false` behavior
confirmed truthful); expired-token path not live-tested; full browser UI
smoke not executed. No commits/push/deploy performed.
