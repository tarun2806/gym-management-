# Identity, Email Identity & Role-Routing Audit — Round 19

Date: 2026-12-05 · Scope: frontend auth/identity/routing + read-only prod diagnostics · Verdict: **FIXED (frontend-only; no backend/authz changes)**

## 1. Reported symptom

- Signed in as `tarunshiva28@gmail.com` → landed on **Member Portal** with **`Failed to fetch`**.
- Google sign-in appeared to "keep loading".

## 2. Root cause — wrong dashboard

**Not an authorization bug.** Verified against the production database (read-only):

| Account | `users.platform_admin` | Memberships |
|---|---|---|
| `tarunshiva28@gmail.com` | `true` | none |
| `heytarun.dev@gmail.com` | `false` | `org_owner` @ power fitness (active) |

Backend promotion works: `FirebaseTokenFilter.syncUserFromToken` / `MeController.maybePromotePlatformAdmin` set `platform_admin` from `PLATFORM_ADMIN_EMAILS` on every authenticated request, and `/api/me/profile` returns `platform_admin: true`.

The defect was **frontend identity degradation**: `AuthContext.mapUser()` fetched `/api/me/profile` with a retry; if both attempts failed (backend unreachable — Render cold start / transient outage), it silently fell back to `role = "member"`, `platformAdmin = false`. `RoleHome` then resolved `member` → `<MemberPortal/>`, which fired 8 member-portal API calls — all failing at network level → raw `TypeError: Failed to fetch` rendered verbatim.

So: **one root cause produced both symptoms** — backend unreachable during sign-in → degraded identity → wrong dashboard → fetch storm → `Failed to fetch`.

## 3. Root cause — `Failed to fetch`

`fetch()` network-level failure (backend down/cold-start/CORS/preflight) throws `TypeError`, which `lib/api.js` propagated raw. Member Portal displayed `e.message` = "Failed to fetch". Confirmed backend healthy at audit time (`GET /api/health` → 200 in 0.42s); the failure window matches Render free-tier cold starts previously documented (R15-1 outage pattern).

## 4. Google sign-in latency — exact stall point

Post-popup chain in `signInWithGoogle()` was fully serial and unbounded:

1. `PUT /api/me/profile` awaited (up to 20s timeout) — response never used.
2. `mapUser()` → `fbUser.reload()` + `GET /api/me/profile` ×2 attempts (up to 40s).
3. `onAuthStateChanged` fired concurrently → a **second** `mapUser()` → duplicate profile GETs.

Worst case ≈ 60s+ of spinner on a cold backend → "keeps loading". `login()` additionally fetched the profile itself and then `mapUser()` fetched it again.

## 5. Fixes implemented (frontend only)

| File | Change |
|---|---|
| `src/lib/api.js` | Network/timeout failures → `ApiError(status=0)` with friendly message; real HTTP statuses preserved |
| `src/lib/homeRouting.js` (new) | `resolveHomeTarget()` — pure routing decision incl. `unavailable` state |
| `src/contexts/AuthContext.jsx` | Per-uid in-flight dedup of `mapUser`; single bounded profile attempt; `profileError` flag on degraded identity; `refreshProfile()` retry; `login()`/`signInWithGoogle()` use one shared mapping (removed duplicate profile GET); Google profile-PUT made non-blocking; disabled-account gate accepts canonical+legacy roles |
| `src/App.jsx` | `RoleHome` uses `resolveHomeTarget`; new `ServiceUnavailable` retry screen — degraded identity can never silently become member |
| `src/contexts/OrganizationContext.jsx` | Tenant state reset when `user.id` changes (account switch) and on logout |
| `src/pages/portal/MemberPortal.jsx` | `describeError()` maps status 0/401/403/404/5xx to distinct messages; refetches on `user.id` change (account-switch isolation) |

## 6. Before / after

| Scenario | Before | After |
|---|---|---|
| Backend down at sign-in | Silent `member` → Member Portal + `Failed to fetch` | `Service temporarily unavailable` + Try again |
| Platform admin, healthy backend | `/platform` (worked) | `/platform` (unchanged) |
| Org owner | Org dashboard (worked) | unchanged |
| Google sign-in, cold backend | up to ~60s serial stalls + duplicate profile GETs | one bounded profile fetch (~≤20s), deduped across auth events |
| Member Portal API failure | "Failed to fetch" | distinct network/401/403/404/5xx messages |
| Account switch A→B | stale org/branch could persist during reload | tenant state reset before B-scoped fetches |

## 7. Test results

- Backend `mvn clean test`: **287/287** (unchanged code — regression only)
- Frontend Vitest: **213/213** (+25 new): api error classification, homeRouting matrix, AuthContext (admin mapping, dedup, profileError, refreshProfile, disabled sign-out), OrganizationContext account switch/logout isolation, MemberPortal error classification
- ESLint: 0 errors (52 pre-existing warnings, unchanged)
- `vite build`: success

## 8. Security confirmation

- No authorization logic weakened: backend `OrgContextService`/`FirebaseTokenFilter` untouched; `platform_admin` still server-derived only; no email-based frontend authorization added; tenant isolation unchanged; no secrets in code or this report.
- Production data/config untouched: read-only SQL SELECTs only; no writes, migrations, keys, or account changes.

## 9. Remaining limitations

- If the backend is down, sign-in now surfaces an explicit unavailable state — correct, but users still cannot use the app until Render recovers (infra, not code).
- `profileError` retries are manual (Try again button / re-login); no auto-polling — deliberate, avoids request storms.
- Other dashboard pages keep their own fetch effects; only Member Portal got the account-switch refetch + error mapping in this scope.
- Authenticated-route Lighthouse/INP not measurable without test credentials — see `ROUND_19_PERFORMANCE_AUDIT.md`.
