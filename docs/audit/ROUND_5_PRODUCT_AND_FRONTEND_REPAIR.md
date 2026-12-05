# Round 5 — Public Website, Organization Activation & Production Frontend Repair

Date: 2026-12-05 · Verdict: **B — Implementation complete; production verification pending owner env-var fix**

## 1. Root-cause analysis (evidence-based)

### Issue A — "site opens on login instead of landing page"
**Already correct in code; stale/incorrect observation.** `App.jsx` routes `/` through `HomeOrApp`, which renders the public `MarketingHome` for logged-out visitors and the role dashboard for authenticated users. Public routes `/features`, `/how-it-works`, `/solutions`, `/pricing`, `/about`, `/contact` exist and require no auth. The owner likely saw `/login` directly, an older deployment, or an authenticated session. Note: the app uses **HashRouter** — canonical URLs are `/#/`, `/#/login`, etc.; path-style `/login` (no hash) resolves to `/` → marketing home.

### Issue B — "no owner activation workflow"
**Already implemented end-to-end.** `Login.jsx` has an `owner` mode: `POST /api/owner/validate-key` → `POST /api/owner/register` (atomic single-use key redemption, org + `org_owner` membership + branch + 14-day trial, all `@Transactional`). Platform admins generate keys via `PlatformActivationKeys.jsx` → `PlatformAdminController`. Flyway V5 provides `activation_keys` (hash-only storage, expiry, revocation). Nothing was missing; the deployed build predates or the flow was undiscoverable.

### Issue C — blank deployed page — **ROOT CAUSE FOUND**
`frontend/src/lib/firebase.js` threw synchronously at module evaluation when any `VITE_FIREBASE_*` var was absent. The deployed bundle `index-CLHOSnrt.js` was inspected: it contains **no Firebase API key / project ID** (no `AIza…`, `authDomain` unresolved) and no `VITE_API_BASE_URL` → `import.meta.env` values were missing at Vercel build time → the throw fired before React mounted → **blank page for every fresh visitor** ("sometimes" = cached older deployments/service-worker variance). Module-eval throws also bypass `ErrorBoundary`.

## 2. Changes implemented (frontend only, 3 files)

| File | Change |
|---|---|
| `src/lib/firebase.js` | Removed module-eval `throw`. Now exports nullable `auth`/`db`/`app` plus `firebaseConfigError` string; init wrapped in try/catch. `firebaseConfig` still exported (Admin provisioning). |
| `src/contexts/AuthContext.jsx` | Guards all `auth` usages (`?.`, early returns); auth-state effect skips `onAuthStateChanged` when `auth` is null; login/signUp/Google/resetPassword return `{ok:false, error}` instead of crashing; exposes `configError` in context. |
| `src/App.jsx` | New `ConfigErrorBanner` — fixed red banner showing the missing-config message; marketing pages still render. |

Net effect: missing env vars → branded banner + working public site + clear sign-in error, instead of a white screen.

## 3. Route architecture (verified, unchanged)

Public: `/` (marketing when logged out), `/features`, `/how-it-works`, `/solutions`, `/pricing`, `/about`, `/contact`, `/login` (contains owner-activation mode), platform `/platform/*` (guarded by `platformAdmin`).
Protected: all management routes under `ProtectedRoute` + `requiredCapability`; role resolution comes from `organization_memberships` via `resolveOrgRole`, never client-claimed roles; unknown roles fall back to `MemberPortal`.

## 4. Activation-key security (verified, unchanged)

SHA-256 hash-only storage, single-use atomic `redeem()`, expiry + revocation checks, platform-admin-only generation, `@Transactional` provisioning, slug-conflict 409, audit logging, client cannot self-assign tier. No new endpoints needed.

## 5. Test results

- `npx vitest run`: **113/113 pass**
- `npm run build`: **PASS** (index 282 kB, firebase chunk 412 kB)
- ESLint on changed files: clean (0 errors)
- Playwright: not run (needs isolated stack + synthetic Firebase accounts)
- Backend: untouched this round (182/182 from Round 6)

## 6. Deployment requirements — MANUAL ACTION REQUIRED

The blank page is primarily a **Vercel configuration defect**, not fully fixable in code:

1. In Vercel → Project → Settings → Environment Variables (Production), set:
   - `VITE_FIREBASE_API_KEY`, `VITE_FIREBASE_AUTH_DOMAIN`, `VITE_FIREBASE_PROJECT_ID`, `VITE_FIREBASE_STORAGE_BUCKET`, `VITE_FIREBASE_MESSAGING_SENDER_ID`, `VITE_FIREBASE_APP_ID` (project `gym-management-1d3a8`)
   - `VITE_API_BASE_URL=https://gympro-backend-0owr.onrender.com`
2. **Redeploy** (env vars are inlined at build time — a redeploy is mandatory).
3. Verify: `https://gympro-taupe-ten.vercel.app/` shows marketing home; `/login` owner mode works; sign-in succeeds.

## 7. Rollback plan

`git checkout -- frontend/src/lib/firebase.js frontend/src/contexts/AuthContext.jsx frontend/src/App.jsx` restores prior behavior. No schema, API, or rules changes were made; nothing to roll back server-side.

## 8. Remaining risks

- Until env vars are set + redeployed, production remains degraded (now with a visible banner instead of blank).
- `VITE_API_BASE_URL` absence means API calls hit the Vercel origin → all backend calls fail even after Firebase is fixed; both var sets are required.
- Playwright authenticated suite still unprovisioned.
