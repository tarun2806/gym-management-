# Rollback & Recovery Plan — Phase 7F

## Rollback decision criteria

Rollback when ANY of:
- `/api/health` fails >5 min after deploy
- Login broken for all users
- Data corruption or cross-tenant leak detected
- Error rate spike in Render logs
- Migration caused Hibernate validate failure

## Frontend rollback (Vercel) — instant, safe

Dashboard → Project → Deployments → select last-known-good → "Instant Rollback" or "Promote to Production".
SPA is static — rollback is atomic, no data impact.

## Backend rollback (Render)

Option A (fast): Render dashboard → service → Events/Deploys → redeploy previous image.
Option B (clean): `git revert <bad-commit> && git push` → auto-rebuild.

## Database recovery — LIMITED (forward-only)

- Flyway migrations are immutable once applied. **No down-migrations exist.**
- Bad migration fix = write NEW `V{n+1}` corrective migration.
- Never `flyway repair`/`clean` against prod; never edit `flyway_schema_history` manually except documented disaster recovery.
- Full restore only from backup (see DATABASE_BACKUP_AND_RESTORE_RUNBOOK) — currently **no verified backup exists**.

## Disaster scenarios

| Scenario | Recovery |
|---|---|
| Bad code deploy | Rollback frontend+backend (above); DB untouched |
| Bad migration | Forward-fix migration; if data corrupted → restore from backup (pending) |
| TiDB outage | App fails health; wait for provider; no local fallback exists |
| Firebase SA key revoked | Generate new key → update Render env → redeploy |
| Credential leak | Rotate per CREDENTIAL_ROTATION_CHECKLIST.md |

## Verification after rollback

`/api/health` 200 → login test → one CRUD smoke test → confirm Flyway at expected version in logs.
