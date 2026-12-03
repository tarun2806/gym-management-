# Backend Deployment Checklist — Render

## Status: DEPLOYED & VERIFIED (2025-12-03)

Live at `https://gympro-backend-0owr.onrender.com` — health OK, CORS locked to Vercel origin, auth enforced.

## Deploy steps (for reference / redeploys)

- [x] Render account + Web Service connected to `tarun2806/gym-management-`, branch `main`
- [x] Runtime: Docker, Dockerfile path `backend/Dockerfile`, root dir `backend`
- [x] Region: Singapore
- [x] Env vars set (see BACKEND_ENVIRONMENT_VARIABLES.md)
- [x] `SPRING_PROFILES_ACTIVE=production`
- [x] `CORS_ALLOWED_ORIGINS=https://gympro-taupe-ten.vercel.app` — **this fixed the startup blocker**
- [x] `FIREBASE_SERVICE_ACCOUNT_JSON` pasted as secret
- [x] TiDB `DB_URL` with TLS verification

## Verified post-deploy

- [x] `/api/health` → `{"status":"ok"}` (after ~60s cold start — free tier)
- [x] CORS preflight from Vercel origin → 200 with exact origin echo
- [x] Protected endpoint without token → 401
- [x] Foreign origin → 403
- [x] Public endpoints (`/api/subscription/plans`, `/api/owner/validate-key`) behave correctly
- [x] Flyway at V8, Hibernate `validate` passed (app started = validation passed)
- [x] Firebase Admin initialized (401s prove token filter active; check Render logs for `FirebaseAuthProvider initialized`)

## Not yet verified (needs your browser/login)

- [ ] Real Firebase login from `gympro-taupe-ten.vercel.app` end-to-end
- [ ] Authenticated CRUD (members, attendance) through the deployed stack
- [ ] Invite emails (requires `MAIL_*` configured)
- [ ] Razorpay checkout (dormant until keys set)

## Known limitations (free tier)

- Sleeps after 15 min idle → ~1 min cold start on first request
- 512 MB RAM — Java heap capped at 75% via `JAVA_TOOL_OPTIONS`
- No persistent disk — fine (stateless app; DB is TiDB Cloud)
- In-memory rate limiting resets on deploy/restart and is per-instance

## Upgrade triggers

Move to Render paid ($7/mo) + keep-alive ping when: real users onboard, cold starts hurt UX, or >1 instance needed (then also replace in-memory rate limiter).
