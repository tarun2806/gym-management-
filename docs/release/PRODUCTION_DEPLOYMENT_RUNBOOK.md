# Production Deployment Runbook — Phase 7F

GymPro deploys automatically via Git integration. This runbook covers release + verification + rollback.

## Normal release (code change → production)

1. **Pre-merge**: `cd backend && mvn test` (181 expected), `cd frontend && npm run build && npx vitest run` (113 expected), `npm run lint` (0 errors)
2. Merge to `main` → Vercel auto-builds frontend, Render auto-builds backend Docker image
3. **Watch deploys**: Vercel dashboard → Deployments; Render dashboard → Events/Logs
4. **Verify backend** (allow ~60s cold start):
   - `curl https://gympro-backend-0owr.onrender.com/api/health` → `{"status":"ok"}`
   - Render logs: look for `FirebaseAuthProvider initialized`, `Successfully validated 11 migrations`, `Started GymProApplication`
5. **Verify frontend**: load `https://gympro-taupe-ten.vercel.app`, login with test account
6. **Smoke test**: dashboard loads, members list loads, one write operation (e.g. add test member → delete)

## Migration review (before any schema change)

- New Flyway migration `V{n}__desc.sql` in `backend/src/main/resources/db/migration/`
- Forward-only; never edit applied migrations
- `ddl-auto=validate` will FAIL deploy if entity/schema mismatch — fix entity or migration, don't disable validate
- Test migration locally against `gympro_it` first

## Environment variable changes

Render dashboard → Environment → save → triggers redeploy. Vercel → Settings → Environment Variables → redeploy.
Never commit secrets; `backend/.env.example` documents contract.

## Rollback

- **Frontend**: Vercel → Deployments → previous deployment → "Instant Rollback" (or promote)
- **Backend**: Render → Events → previous deploy → rollback; or `git revert` + push (auto-redeploys)
- **Database**: migrations are forward-only — NO automatic rollback. If a bad migration applied, write a NEW forward migration to fix (never edit history, never drop prod tables)

## Failure handling

| Symptom | Likely cause | Action |
|---|---|---|
| Backend won't start | Missing env var / bad DB_URL / Firebase creds | Check Render logs for `Missing/invalid production configuration` or Flyway error |
| 401s everywhere | Firebase SA JSON wrong/expired | Verify `FIREBASE_SERVICE_ACCOUNT_JSON` matches active key |
| CORS errors in browser | `CORS_ALLOWED_ORIGINS` mismatch | Must exactly equal `https://gympro-taupe-ten.vercel.app` |
| Cold start timeouts | Free tier sleep | Wait ~60s, retry; consider paid plan |
| Flyway validation error | Entity/migration drift | Fix forward; do NOT disable validate |

## Incident response

1. Check `/api/health` → if down, check Render logs immediately
2. Check TiDB Cloud console → DB reachable?
3. Check Firebase Console → service account key valid?
4. Worst case: rollback frontend (instant) + backend (redeploy previous commit); DB stays (forward-only)
