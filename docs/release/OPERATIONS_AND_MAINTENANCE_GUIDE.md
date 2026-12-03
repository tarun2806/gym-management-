# Operations & Maintenance Guide — Phase 7G

## Local development

```bash
# Prereqs: Java 25, Maven, Node 22+, Docker Desktop
cd backend && docker compose up -d          # MySQL :3307 (gympro + gympro_it)
# backend/.env already has DB_*, FIREBASE_* (spring-dotenv auto-loads)
cd backend && mvn spring-boot:run           # :8090
cd frontend && npm install && npm run dev   # :5173
```

## Tests

```bash
cd backend && mvn test        # 108 tests
cd frontend && npx vitest run # 113 tests
cd frontend && npm run lint   # 0 errors expected
cd frontend && npm run build  # production build
# E2E (isolated): see PLAYWRIGHT_E2E_REPORT.md repro steps
```

## Deploy

Auto on push to `main` (Vercel frontend + Render backend). Manual env changes via dashboards — see PRODUCTION_DEPLOYMENT_RUNBOOK.md.

## Logs & monitoring

| What | Where |
|---|---|
| Backend logs | Render dashboard → Logs (structured Spring logs; look for `FirebaseAuthProvider initialized`, Flyway, exceptions) |
| Frontend deploys | Vercel dashboard → Deployments |
| Health | `GET /api/health` (public) — use UptimeRobot/Better Stack free tier for external ping |
| DB | TiDB Cloud console → cluster metrics |
| Auth failures | Backend logs — `ID token verification failed` (debug level) |

## No monitoring/alerting exists yet — recommended (free)

- UptimeRobot: ping `/api/health` every 5 min → email alert
- Render: enable workspace notifications for deploy failures
- Vercel: deployment failure emails (default on)
- Optional later: Sentry (frontend+backend error tracking)

## Common troubleshooting

| Symptom | Check |
|---|---|
| Backend down/cold | Render logs; free-tier sleep — wait ~60s |
| Login fails | Firebase Auth enabled providers; SA key valid; `FIREBASE_PROJECT_ID` correct |
| CORS error | `CORS_ALLOWED_ORIGINS` exact match to Vercel URL |
| DB errors | TiDB console reachable; `DB_URL` TLS params; password rotated? |
| Flyway error | Never edit applied migrations; fix forward |
| Emails not sending | `MAIL_*` unset → expected; configure SMTP |

## Routine maintenance checklist (weekly)

- [ ] `/api/health` responds <2s warm
- [ ] Render logs: no recurring exceptions
- [ ] `git status` clean; `main` synced
- [ ] Review npm/Maven dependency updates quarterly
- [ ] Verify backup exists (once configured)
- [ ] Check TiDB storage/connection metrics
