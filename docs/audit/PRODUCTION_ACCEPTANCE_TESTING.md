# Round 10 — Production Acceptance Testing

Date: 2026-12-05 · Scope: read-only probes against live production (Vercel + Render). Synthetic/invalid inputs only; no real data touched, no writes to production, no credentials used. Commit under test: `3ec308e`.

## Results

### 1. Public website

| Test | Status | Evidence |
|---|---|---|
| Landing page HTML serves | ✅ PASS | `GET /` → 200, valid HTML shell |
| SPA rewrite / deep links | ✅ PASS | `GET /login` → 200 (rewrites to index.html) |
| Marketing bundle deployed | ✅ PASS | `index-BmxbI3p3.js` contains Round 5 graceful-degradation fix + inlined Firebase config + `onrender.com` API base (Round 6) |
| Marketing page chunks | ✅ PASS | `Home-uXlZxrqk.js` etc. return 200 |
| Visual render / mobile responsiveness / console errors | ⚠️ NOT TESTED | Requires real browser session; asset-level checks all pass but pixel-level verification needs manual/browser check |

### 2. Authentication & API security

| Test | Status | Evidence |
|---|---|---|
| Backend health | ✅ PASS | `GET /api/health` → 200 (~1.5s cold start on Render free tier) |
| Unauthenticated API denied | ✅ PASS | `/api/me/profile`, `/api/members`, `/api/membership-plans`, `/api/organizations`, `/api/admin/users`, `/api/reports` all → **401** |
| Bogus Bearer token | ✅ PASS | `Authorization: Bearer invalid.token.here` → 401 |
| `/api/owner/register` unauthenticated | ✅ PASS | POST → 401 |
| Error responses | ✅ PASS | Clean `{"message":"unauthorized"}` — no stack traces/config leakage |
| Login/logout, email verification, session persistence, expired tokens | ⛔ BLOCKED | Requires synthetic Firebase test accounts (not provisioned) |

### 3. Organization owner activation

| Test | Status | Evidence |
|---|---|---|
| `POST /api/owner/validate-key` reachable | ✅ PASS | Invalid key `INVALID-KEY-TEST` → **404 "invalid activation key"** — correct by design (`requireKey` → NOT_FOUND) |
| Wrong-method rejection | ✅ PASS | GET on validate-key → 405 |
| Key generation (platform admin) | ⛔ BLOCKED | Requires platform-admin Firebase account |
| Valid key → register → org creation → single-use | ⛔ BLOCKED | Requires a real activation key + verified Firebase user; not created per safety rules |
| Deployed backend is current | ✅ PASS | Owner endpoints respond with current code paths (404/405 semantics match `OwnerRegistrationController`) |

### 4. Role-based access (all roles)

| Test | Status | Evidence |
|---|---|---|
| Backend denies unauthenticated | ✅ PASS | 401 across all probed endpoints |
| Role enforcement per role (platform admin, owner, admin, manager, trainer, staff, member) | ⛔ BLOCKED | Requires 7 synthetic Firebase accounts + memberships; authorization logic verified by 182 backend unit tests + rules emulator, but not exercised against production |
| Frontend route/capability hiding | ⚠️ NOT TESTED | Code-reviewed (Round 5); needs authenticated browser sessions |

### 5. Business workflows (branches, members, plans, attendance, trainers, classes, payments, reports)

⛔ **BLOCKED across the board** — all require authenticated org context. Backend logic covered by 182/182 unit tests locally; production write-paths deliberately not exercised (no synthetic tenant exists; creating one requires an activation key — owner action).

### 6. Frontend quality

| Test | Status | Evidence |
|---|---|---|
| Blank-page prevention | ✅ PASS | Round 5 fix live; graceful-degradation code confirmed in deployed bundle |
| Security headers | ✅ PASS | `x-content-type-options: nosniff`, `x-frame-options: DENY`, `referrer-policy`, HSTS on both Vercel and Render |
| CORS | ✅ PASS | Preflight from `gympro-taupe-ten.vercel.app` → correct `access-control-allow-origin`, methods, credentials flow; no wildcard |
| Loading/empty/error states, form validation, console errors | ⚠️ NOT TESTED | Needs interactive browser session |

### 7. Backend & infrastructure

| Test | Status | Evidence |
|---|---|---|
| Health endpoint | ✅ PASS | 200 |
| Flyway/schema | ✅ PASS (indirect) | App serves requests; schema at V11 per local run against same TiDB |
| TLS | ✅ PASS | HTTPS enforced (HSTS headers present) |
| Rate limiting | ⚠️ NOT TESTED | Endpoint exists in code; not probed to avoid lockouts |

## Summary

- **PASS: 14** — all unauthenticated/external-surface checks
- **BLOCKED: 9** — everything requiring authenticated test identities
- **NOT TESTED: 4** — browser-visual checks
- **FAIL: 0**

## Verdict: **B — externally verified surface is healthy; authenticated acceptance remains blocked on test-account provisioning**

No security or functional failures found in anything testable without credentials. To unblock the remaining ~13 checks: provision the 7 synthetic Firebase accounts + one activation key on a **non-production** Firebase project/TiDB schema (per Round 4 plan), or authorize creation on production with synthetic data only.
