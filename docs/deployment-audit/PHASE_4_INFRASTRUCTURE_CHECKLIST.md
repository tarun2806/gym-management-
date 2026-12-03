# Phase 4 — Infrastructure Checklist (manual execution order)

All items are manual — nothing executed by the agent.

## Pre-flight (repo state)
- [ ] Working tree has Phase-2 changes uncommitted (Dockerfile, vercel.json, SA-JSON env, CI cleanup, docs/) — **commit before connecting repos** so deploys build the right code
- [ ] `git push` after commit

## 1. MySQL database
- [ ] Choose provider (Enzonic free for demo / Aiven $5 for launch)
- [ ] Create account → provision MySQL 8.4 → create empty schema `gympro` + dedicated user
- [ ] Record: JDBC host, port, schema, user, password, TLS requirements
- [ ] Test connectivity locally: `mysql -h HOST -u USER -p --ssl-mode=VERIFY_IDENTITY`

## 2. Firebase
- [ ] Console → Authentication → confirm Email/Password enabled (+Google if used)
- [ ] Service accounts → Generate new private key → save JSON securely (delete local copy after pasting into Render)

## 3. Render backend
- [ ] Account → New Web Service → repo → Docker → `backend/Dockerfile` → Singapore → Free (or $7)
- [ ] Env vars per Master Sheet Table B (all secrets marked secret)
- [ ] Health check `/api/health` → deploy → confirm `{"status":"ok"}` + Flyway V1–V8 in logs
- [ ] Negative tests: `/api/members` no token → 401; bad token → 401; webhook unsigned → 400

## 4. Vercel frontend
- [ ] Account → Import repo → root `frontend` → env vars per Table A
- [ ] `VITE_API_BASE_URL` = Render URL → deploy
- [ ] Verify marketing pages + login render; SPA deep-link refresh works

## 5. Cross-wiring
- [ ] Set Render `CORS_ALLOWED_ORIGINS` = exact Vercel origin (+ `APP_BASE_URL`) → redeploy
- [ ] Login with real Firebase user → dashboard loads → member list scoped correctly
- [ ] Platform admin → `/#/platform` only; no tenant leak

## 6. Demo data (demo schema only)
- [ ] Platform admin creates activation key → owner registers demo org → seed minimal demo members
- [ ] **Never** import Fitness Den or `gympro`/`gympro_it` data

## 7. Operations
- [ ] `MAIL_*` env vars if invite emails wanted (else feature silently off)
- [ ] Uptime monitor on `/api/health` (UptimeRobot free)
- [ ] Off-site DB dumps via `scripts/backup-db.sh` on a schedule
- [ ] Review Render/Vercel logs after first real traffic

## 8. Go-live decision
- [ ] Accept free-tier cold starts + 1-day backups → demo OK
- [ ] Real users → upgrade Render $7 + Aiven $5 before onboarding gyms
