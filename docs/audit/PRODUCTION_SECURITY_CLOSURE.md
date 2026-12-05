# Round 6 — Production Security Closure

Date: 2026-12-05 · Scope: read-only verification of the live Vercel deployment and local security posture. No commits, deploys, or production changes were made.

## Evidence summary

| # | Check | Status | Evidence |
|---|-------|--------|----------|
| 1 | Deployed bundle includes Round 5 Firebase fix | ✅ PASS | Live `index.html` now serves `index-BmxbI3p3.js` (new hash post-push `a88855a`). Bundle contains `firebaseConfigError` / "Firebase is not configured" graceful-degradation code. |
| 2 | Public landing page loads without auth | ✅ PASS (code+asset level) | `/` → `HomeOrApp` → `MarketingHome` when logged out (unchanged, verified in `App.jsx`). Lazy `Home-uXlZxrqk.js` chunk returns HTTP 200 and contains marketing copy ("Get Started"). Full visual render not re-verified in a browser this round. |
| 3 | Seven Vercel env vars present | ✅ PASS (bundle-verified) / ⚠️ dashboard UNVERIFIED | Bundle contains an inlined Firebase `AIza…` API key and `gympro-backend-0owr.onrender.com` — proving all `VITE_FIREBASE_*` vars and `VITE_API_BASE_URL` were set at build time. Vercel dashboard names-only check not possible (no CLI auth). |
| 4 | Firebase authorized domains | ❌ UNVERIFIED | Console-only setting; `firebase` CLI unauthenticated. Must include `gympro-taupe-ten.vercel.app` (+ `localhost` for dev). |
| 5 | Google API key restrictions | ❌ UNVERIFIED | Console-only (GCP → Credentials). Recommend HTTP-referrer restriction to the Vercel domain + Identity Toolkit/Token Service API scope. |
| 6 | Local Firestore rules + emulator tests | ✅ PASS | `firestore.rules` (158 lines) denies all legacy business collections; org collections scoped to membership/platform-admin checks. Emulator suite re-run this round: **149/149 pass**. |
| 7 | Live production Firestore rules match local | ❌ UNVERIFIED | `firebase` CLI has no authorized account; cannot fetch deployed rules. Live rules may still be the pre-lockdown permissive version. |
| 8 | No secrets/credentials in frontend assets | ✅ PASS | `index-BmxbI3p3.js` scanned: no `private_key`, `service_account`, `client_email`, PEM blocks, DB URLs/credentials, JWT secrets, or Razorpay keys. `frontend/.env` holds only the 7 public `VITE_*` vars; no `.env`/service-account JSON tracked in git. |
| 9 | Backend verifies Firebase ID tokens server-side | ✅ PASS | `FirebaseAuthProvider.verifyIdToken()` via Admin SDK; fail-closed when credentials absent; enforces service-account/project identity match. Backend healthy on :8090 against TiDB `gympro` (Flyway V11 current). |
| 10 | Org/branch authorization enforced | ✅ PASS | `OrgContextService` resolves roles solely from `organization_memberships` (active status + org standing); per-module `requireBackoffice`/`requireOps`/`requireFinance`/`requirePlanAdmin` guards; client-supplied roles/org IDs never trusted. Round 2 fixes intact. |

## Firestore rules deployment (prepared, NOT executed)

```bash
# Requires: firebase login (interactive, owner action)
firebase deploy --only firestore:rules --project gym-management-1d3a8
# First, diff live vs local (read-only):
firebase firestore:rules:get --project gym-management-1d3a8   # or firebase deploy --only firestore:rules --dry-run where supported
```

**Rollback plan:** rules are versioned in git — `git checkout <prev-sha> -- firestore.rules && firebase deploy --only firestore:rules --project gym-management-1d3a8`. Firebase also keeps rules release history in Console → Firestore → Rules → release history for one-click rollback. Note: the app uses **zero** client Firestore business-data access, so deploying tighter rules cannot break the frontend; worst case it only affects legacy console usage.

## Remaining owner actions

1. `firebase login` then deploy rules (command above) — closes the last UNVERIFIED security item.
2. Firebase Console → Auth → Authorized domains: confirm `gympro-taupe-ten.vercel.app`.
3. GCP Console → Credentials → web API key → add HTTP-referrer restriction (`gympro-taupe-ten.vercel.app/*`) and API restriction (Identity Toolkit, Token Service).
4. Optional: open the live site in a browser to visually confirm the landing page (asset-level checks all pass).

## Verdict

**B− — Deployment verified healthy; production-secure status withheld.** The blank-page fix and all seven env vars are confirmed live, secrets scan is clean, and backend authorization is intact. GymPro must **not** be marked production-secure until live Firestore rules are compared/deployed and the two Firebase console settings are verified — all three are ~5 minutes of console work.
