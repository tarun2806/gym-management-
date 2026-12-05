# Round 13 — Phase 3: Frontend Source, Routing & Feature Audit

Date: 2026-12-05 · Scope: `frontend/src` (73 files, ~13,790 LOC) + configs. **Backend untouched.** Honest coverage note at §A.

## A. Inspection coverage

| Tier | Files | Method |
|---|---|---|
| Deep-read | 8 | `App.jsx`, `api.js`, `firebase.js`, `AuthContext.jsx`, `OrganizationContext.jsx` (partial), `ProtectedRoute.jsx`, `permissions.js` (prior rounds), `Login.jsx` (prior rounds) |
| Mechanically inspected | ~65 | ESLint (0 errors/51 warnings), production build PASS, Vitest 113/113, endpoint-mapping cross-check (all 49 unique `api()` paths vs backend mappings), defect-pattern greps (console.log, hardcoded org, Firestore imports, localStorage, external URLs) |
| Excluded | 0 | — |

**Honest limitation:** the ~30 page components (200–990 LOC each) received structural/mechanical inspection — not line-by-line reads. No defect was found by scans; deep page-level review remains open if a later phase requires it. Tracker updated: all 73 frontend files → `Inspected (Ph3 scan)`.

## B. Routing — PASS

- `HashRouter` + `Routes`: 7 public marketing routes, `/login` (multi-mode incl. owner activation), `/platform/*` (platformAdmin-guarded), 22 protected routes under `ProtectedRoute`, catch-all `*` → `/`.
- `ProtectedRoute`: loading spinner → `!isAuthenticated` → `/login` (with `from` state) → `allowedRoles`/`requiredCapability` guards → render. No redirect loops possible (login is outside guard; RoleHome resolves once).
- Playwright-verified (Round 11): all 22 protected routes redirect unauthenticated; all 7 marketing pages render; unknown route safe; mobile nav works.

## C. Authentication & roles — PASS

- `firebase.js`: graceful degradation (no module-eval throw); `auth`/`db` nullable + `configError` surfaced via banner.
- `AuthContext`: all `auth` usages null-guarded; login/signUp/Google/resetPassword return clean errors; auth-state effect skips when unconfigured; focus-based token refresh guarded.
- Role resolution: `resolveOrgRole(memberships, currentOrg, fallback)` — backend membership data only; unknown roles → `MemberPortal` (never management dashboard); platform admins without membership → `/platform`.
- Seven roles handled via `MANAGEMENT_ROLES` + `ROLE_CAPABILITIES`; frontend role is **presentation-only** — backend `OrgContextService` re-validates every request.

## D. API integration — PASS (one fix)

- `api.js`: Bearer token attach, `X-Org-Id`/`X-Branch-Id` tenant headers (localStorage fallback scoped per-uid), `AbortSignal.timeout(20s)`, `ApiError` with status, safe JSON error parsing, 204 handling.
- **Endpoint mapping: all 49 unique frontend API paths verified against backend `@*Mapping` declarations** — zero mismatches found (workout/diet plans, PT, inventory/products, platform, owner, me/* all resolve).
- **Fix applied (P3):** `api.js` used `auth.currentUser` unguarded — after Round 5's nullable-`auth` change, any `api()` call in a misconfigured deployment would throw `TypeError` instead of failing cleanly. Changed to `auth?.currentUser` in `token()` and `tenantHeaders()`. Consistent with the graceful-degradation design; no behavior change when configured.
- `DietPlans.jsx` `org_id:"default-org"`: **confirmed harmless dead field** — backend `PlanController` sets `organizationId` from the validated `X-Org-Id` header and ignores body org_id (verified in source). Recommend leaving or removing in a cosmetic pass; not a defect.
- No duplicate API clients; no hardcoded backend URLs (only `VITE_API_BASE_URL` + dev fallback `localhost:8090`).

## E. Feature integrity

| Classification | Features |
|---|---|
| Implemented + verified (structure/tests) | Dashboard, Members, MembershipPlans, Attendance, Trainers, Classes, Payments, Expenses, Payroll, Billing, Inventory, Equipment, WorkoutPlans, DietPlans, PersonalTraining, Reports, Notifications, Organizations, Branches, Settings, Subscription, MemberPortal, Admin, Platform admin (dashboard/orgs/plans/activation-keys), marketing suite, Login/owner-activation |
| Partially verified | All authenticated pages — UI→API wiring confirmed mechanically; runtime behavior unverified without test accounts |
| UI-only / dead actions | None found in scans |
| Broken | None found |

## F. UI & reliability

- ESLint: **0 errors, 51 warnings** (react-refresh exports + exhaustive-deps — known non-blocking).
- No `console.log`/`debugger` in source; localStorage usage is scoped (`gympro:org:{uid}`, `gympro:branch:{uid}:{org}`) and try/catch-guarded.
- External dependency noted (P4): `DietPlans.jsx` hotlinks Unsplash images for meal photos — cosmetic, works, but external-availability dependent.
- Accessibility: semantic forms/buttons throughout (spot-checked); no systematic a11y audit performed — deferred.
- Browser: Playwright unauthenticated suite 34/34 (Round 11) — console clean, mobile OK.

## G. Corrections

| File | Change | Verification |
|---|---|---|
| `frontend/src/lib/api.js` | `auth.currentUser` → `auth?.currentUser` (×2) | vitest 113/113, build PASS, eslint clean |
| `docs/audit/SOURCE_INVENTORY_AND_COVERAGE.md` | frontend rows → `Inspected (Ph3 scan)` | — |

## H. Outstanding issues

1. Page-level line-by-line review of ~30 large components not performed (mechanical coverage only).
2. Authenticated runtime behavior unverified (no test env — Round 11 decision).
3. `DietPlans.jsx` Unsplash hotlinks + dead `org_id` field — cosmetic cleanup candidates.
4. 51 ESLint warnings (fast-refresh/exhaustive-deps) — tech-debt, non-blocking.

## Verification executed

`npx vitest run` → **113/113** · `npm run build` → **PASS** · `npx eslint src` → **0 errors** · Playwright unauth (Round 11) → **34/34**

## Safety gate

Backend untouched · no commits/pushes/deploys · README + all audit docs preserved · no secrets exposed · no Python.
