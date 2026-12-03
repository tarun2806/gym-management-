# Playwright E2E Report — Phase 6E

## Configuration (verified intact)

- `frontend/playwright.config.js` — Vite dev server on :5174, API via `E2E_API_BASE_URL`
- `frontend/e2e/helpers.js` — `apiBase()` refuses dev hosts; `requireTestDatabase()` demands `E2E_DB_NAME=gympro_it`
- Specs cover: all 7 roles (platform admin, owner, org admin, branch manager, staff, trainer, member), auth, authorization, CRUD, responsive, routing, mobile, screenshots

## Last full run (prior session, isolated env)

**67/67 PASS** — Vite :5174 → Spring Boot :8091 → MySQL `gympro_it`, 7 real Firebase identities.
Verified: role dashboards, cross-tenant denial, member CRUD, booking, attendance, responsive/mobile.

## This phase

Not re-executed — requires the isolated E2E stack (backend :8091 + `gympro_it` DB + 7 Firebase test accounts' passwords in env). Production E2E is prohibited by design (destructive tests must not touch prod).

## To reproduce

```bash
# backend :8091 → gympro_it
cd backend && DB_URL='jdbc:mysql://localhost:3307/gympro_it?...' PORT=8091 \
  FIREBASE_SERVICE_ACCOUNT_PATH=$PWD/firebase-service-account.json \
  CORS_ALLOWED_ORIGINS='http://localhost:5174,http://127.0.0.1:5174' mvn spring-boot:run &
# frontend :5174
cd frontend && VITE_API_BASE_URL=http://localhost:8091 npm run dev -- --port 5174 &
# run
cd frontend && E2E_PORT=5174 E2E_API_BASE_URL=http://localhost:8091 E2E_DB_NAME=gympro_it \
  E2E_PASSWORD=... E2E_OWNER_EMAIL=... npx playwright test
```

## Coverage vs Phase 6 requirements

| Required journey | Covered? |
|---|---|
| Login/logout | ✅ (in suite) |
| Dashboard/navigation | ✅ |
| Member management | ✅ |
| Membership workflows | ✅ (partial — expiry is scheduler-driven) |
| Class booking | ✅ |
| Attendance | ✅ |
| Role restrictions | ✅ (7 roles) |
| Form validation | ✅ partial |
| Error handling | ✅ partial |
| Mobile navigation | ✅ |
| Session expiry | ⚠️ not explicitly — token expiry handled by Firebase SDK; recommend adding a spec |

## Recommendation

Add one spec: force-expired/invalid token → assert redirect to login + no stale data render.
