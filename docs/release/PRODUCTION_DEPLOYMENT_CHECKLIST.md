# GymPro — Production Deployment Checklist (Round 14)

Date: 2026-12-05 · Companion to `PRODUCTION_DEPLOYMENT_RUNBOOK.md` (deploy mechanics) and `RELEASE_READINESS_REPORT.md` (verdict). Check items only with evidence; do not check unverified items.

## A. Pre-deploy gates

- [ ] **Backend reachable FIRST**: `curl -m 90 https://gympro-backend-0owr.onrender.com/api/health` → `{"status":"ok"}` — Round 15 found TCP-open/HTTP-timeout outage (R15-1); resolve in Render dashboard before anything else

- [ ] `cd backend && mvn test` — expect 196 pass + 7 DB tests (require MySQL/Docker or CI green)
- [ ] `cd frontend && npm run lint` — 0 errors
- [ ] `cd frontend && npm run test` — 113/113
- [ ] `cd frontend && npm run build` — PASS
- [ ] `npm run test:rules` — 165/165 (Firestore emulator)
- [ ] New Flyway migrations reviewed: forward-only, tested on `gympro_it`
- [ ] `git status` clean of unintended changes; no secrets staged

## B. Environment (Render backend / Vercel frontend)

- [ ] `SPRING_PROFILES_ACTIVE=production`
- [ ] `DB_URL` uses `sslMode=VERIFY_IDENTITY`; `DB_USER`/`DB_PASSWORD` set (TiDB)
- [ ] `FIREBASE_SERVICE_ACCOUNT_JSON` (inline) or `_PATH` + `FIREBASE_PROJECT_ID`
- [ ] `PLATFORM_ADMIN_EMAILS` = owner email(s)
- [ ] `CORS_ALLOWED_ORIGINS` = `https://gympro-taupe.vercel.app` (exact, no localhost)
- [ ] `APP_BASE_URL` = frontend URL
- [ ] `VITE_API_BASE_URL` = `https://gympro-backend-0owr.onrender.com` (frontend env)
- [ ] `VITE_FIREBASE_*` all six set to production project
- [ ] Optional: `RAZORPAY_*`, `MAIL_*`, `VITE_RAZORPAY_KEY_ID`, `VITE_CONTACT_EMAIL`

## C. Deploy & verify

- [ ] Merge/push triggers Vercel + Render auto-deploy (or manual deploy)
- [ ] Backend logs: `FirebaseAuthProvider initialized`, `Successfully validated N migrations`, `Started GymProApplication`
- [ ] `curl https://gympro-backend-0owr.onrender.com/api/health` → `{"status":"ok"}` (503 = DB problem — do NOT route traffic)
- [ ] Frontend loads; login works; dashboard renders
- [ ] Smoke: create/read/update one member in the acceptance org; verify in DB

## D. First-run provisioning (one-time, owner)

- [ ] Platform admin signs in → generates first activation key
- [ ] Owner redeems key → org + owner membership created
- [ ] Create first branch; seed subscription plans (platform admin → Plans)
- [ ] Optional: SMTP config for invite emails (else use copy-link)
- [ ] Optional: Razorpay KYC + keys + webhook secret for payments

## E. Acceptance & rollback readiness

- [ ] Run `ROLE_BASED_ACCEPTANCE_TEST_PLAN.md` (at least owner + member + one negative sweep)
- [ ] Confirm backup exists: `scripts/backup-db.sh` output stored off-site; restore drill performed once (`DATABASE_BACKUP_AND_RESTORE_RUNBOOK.md`)
- [ ] Rollback path known: Vercel instant rollback + Render previous deploy + Flyway is forward-only (code rollback only; never edit applied migrations)
- [ ] Monitoring: Render health checks + log review cadence assigned

## F. Go / no-go

- [ ] All P0/P1 register items closed or explicitly accepted (`RELEASE_READINESS_REPORT.md` §7)
- [ ] Owner sign-off recorded
