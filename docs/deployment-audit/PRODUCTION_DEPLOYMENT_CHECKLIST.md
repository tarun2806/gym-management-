# Production Deployment Checklist

## Phase 0 — code prerequisites (small, safe changes — need approval)
- [x] `backend/Dockerfile` — multi-stage Maven build → JRE 25, non-root, `JAVA_TOOL_OPTIONS=-Xmx384m`
- [x] `FirebaseAuthProvider` — accept `FIREBASE_SERVICE_ACCOUNT_JSON` inline env (fallback: path → ADC)
- [x] `frontend/vercel.json` — Vite preset + `/* → /index.html` rewrite
- [ ] Optional `render.yaml` blueprint
- [x] CI: obsolete Firebase Hosting deploy jobs removed

## Phase 1 — accounts & services
- [ ] Vercel account (GitHub login) — Hobby
- [ ] Render account (GitHub login) — free first
- [ ] Enzonic account — provision MySQL 8.4 free DB; record host/port/db/user/pass + TLS mode; verify console allocation vs published limits
- [ ] Confirm Firebase project `gym-management-1d3a8` has Auth providers enabled (email/password + Google if used)

## Phase 2 — database
- [ ] Create empty prod schema on hosted MySQL (demo data only — never Fitness Den)
- [ ] Verify TLS connectivity with a local `mysql` client before wiring Render
- [ ] Note backup schedule/retention; plan off-site `backup-db.sh` dumps

## Phase 3 — backend deploy (Render)
- [ ] New Web Service → Docker → repo `tarun2806/gym-management-`, dockerfile `backend/Dockerfile`, region Singapore
- [ ] Env vars: `DB_URL` (TLS), `DB_USER`, `DB_PASSWORD`, `FIREBASE_PROJECT_ID`, `FIREBASE_SERVICE_ACCOUNT_JSON`, `CORS_ALLOWED_ORIGINS` (placeholder until Vercel URL known), `PLATFORM_ADMIN_EMAILS`, `APP_BASE_URL`, `MAIL_*` if invites needed
- [ ] Health check path `/api/health`; confirm Flyway V1–V8 applied; verify `/api/health` → ok
- [ ] Smoke: unauthenticated `/api/members` → 401; bad token → 401

## Phase 4 — frontend deploy (Vercel)
- [ ] Import repo → root `frontend` → build `npm run build` → output `dist`
- [ ] Env vars: six `VITE_FIREBASE_*` + `VITE_API_BASE_URL`=<Render URL>
- [ ] Deploy; verify login page loads, marketing pages render

## Phase 5 — integration & security pass
- [ ] Update `CORS_ALLOWED_ORIGINS` to exact Vercel origin → redeploy backend
- [ ] Register demo org via owner flow (activation key from platform admin) — demo data only
- [ ] Verify: login, dashboard, member CRUD, platform-admin scope, member portal, 401/403 boundaries
- [ ] Verify webhook endpoint rejects unsigned POST
- [ ] Set up uptime check on `/api/health`; review Render logs

## Phase 6 — go-live decision
- [ ] Accept cold-start behavior OR upgrade Render to $7 + Aiven $5
- [ ] Enable custom domain + TLS (Vercel + Render both provide managed TLS)
- [ ] Decide CI deploy strategy (keep Firebase Hosting job? new pipeline?)
- [ ] Document rollback (Render rollback to previous deploy; DB restore test)
