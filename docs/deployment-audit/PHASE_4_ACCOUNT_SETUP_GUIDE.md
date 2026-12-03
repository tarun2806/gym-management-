# Phase 4 — Cloud Account & Infrastructure Setup Guide

Manual setup only — nothing here has been executed. All values are placeholders; never commit real secrets.

## STEP 1 — Vercel (frontend)

1. Sign up: https://vercel.com/signup (GitHub OAuth recommended)
2. **Add New → Project → Import** `tarun2806/gym-management-`
3. Configure:
   - **Root Directory**: `frontend`
   - **Framework Preset**: Vite (auto-detected)
   - **Build Command**: `npm run build` (default)
   - **Output Directory**: `dist` (default)
   - **Node.js**: 22.x (CI uses 22)
4. `frontend/vercel.json` already provides: SPA rewrite `/* → /index.html` + security headers (nosniff, DENY, Referrer-Policy). No dashboard changes needed for routing.
5. Add env vars (Production scope) — see `PHASE_4_ENVIRONMENT_VARIABLE_MASTER.md` Table A. `VITE_API_BASE_URL` must be the Render backend URL — **deploy backend first or update + redeploy after**.
6. Deploy → note the `https://<project>.vercel.app` URL → this becomes `CORS_ALLOWED_ORIGINS` on Render.

## STEP 2 — Render (backend)

1. Sign up: https://render.com/register (GitHub OAuth)
2. **New → Web Service → connect repo** `tarun2806/gym-management-`
3. Configure:
   - **Runtime**: Docker
   - **Dockerfile Path**: `backend/Dockerfile` (build context = `backend/`)
   - **Region**: Singapore
   - **Plan**: Free (512 MB, spins down 15 min) for demo; $7/mo (0.5c-512mb) for always-on
   - **Health Check Path**: `/api/health`
   - Port: auto (`PORT` env injected; app reads `server.port=${PORT:8090}`)
4. Env vars — see Master Sheet Table B. Critical:
   - `FIREBASE_SERVICE_ACCOUNT_JSON` — paste the **entire** service-account JSON as a secret env var (marks secret automatically)
   - `DB_URL` — `jdbc:mysql://HOST:3306/DB?useSSL=true&requireSSL=true&verifyServerCertificate=true` (add provider CA params if required — see MySQL doc)
   - `CORS_ALLOWED_ORIGINS` — exact Vercel origin, no wildcards
   - `SPRING_PROFILES_ACTIVE=production` — activates `ProductionConfigValidator` fail-fast checks
5. Deploy → verify `https://<svc>.onrender.com/api/health` → `{"status":"ok"}` and Flyway V1–V8 applied in logs.

## STEP 3 — MySQL provider

See `PHASE_4_MYSQL_PROVIDER_COMPARISON.md`. Short version:
- **Demo (₹0)**: Enzonic free MySQL 8.4 — https://enzonic.dev (no card; US region; scale-to-zero after 5 min idle; 1-day backup retention)
- **Launch (≈₹440/mo)**: Aiven MySQL Developer — https://aiven.io ($5/mo, always-on, 8 GB, daily backups)
- Provision an **empty** database + dedicated user scoped to that schema. Never reuse dev/E2E databases.

## STEP 4 — Firebase (existing project `gym-management-1d3a8`)

No new project needed. Non-secret details:
- Project ID: `gym-management-1d3a8`
- Web app ID: `1:628806560510:web:a858803858f30d965713af`
- Auth domain: `gym-management-1d3a8.firebaseapp.com`
- Storage bucket: `gym-management-1d3a8.firebasestorage.app`
- Sender ID: `628806560510`

Required console checks (Firebase Console → Authentication → Sign-in method):
- Email/Password: **enabled**
- Google: enabled **only if** Google sign-in is offered (code path exists in `AuthContext`)

Service account (for Render):
1. Firebase Console → Project settings → **Service accounts** → **Generate new private key**
2. Downloads a JSON — this is the `FIREBASE_SERVICE_ACCOUNT_JSON` value
3. Store ONLY in Render env vars (secret). Never commit, never put in `VITE_*`.
4. Required permission: the SA needs **Firebase Auth Admin** (token verification) — the default "Firebase Admin SDK Administrator Service Agent" role covers it.

## STEP 5 — Cross-wiring order

1. MySQL DB provisioned → get JDBC host/port/credentials
2. Render backend deployed with all env vars (CORS can initially include Vercel URL if known, else update after step 3)
3. Vercel frontend deployed with `VITE_API_BASE_URL` = Render URL
4. Update `CORS_ALLOWED_ORIGINS` on Render to exact Vercel origin → redeploy
5. Smoke test: login (existing Firebase user), dashboard, member list, `/api/health`, platform-admin scope
6. Seed demo org via owner-registration + platform-issued activation key — **demo data only**
