# Final Project Handover — GymPro

## Architecture

```
React 19 SPA (Vercel)  ──HTTPS──▶  Spring Boot API (Render, Docker, Java 25)
     Firebase JS SDK                 │  Firebase Admin SDK (token verify)
     Tailwind CSS                    ▼
                              TiDB Cloud MySQL (schema: gympro)
                              Flyway V1–V14 · Hibernate validate
```

- **Frontend** `frontend/`: React Router SPA, `src/lib/api.js` attaches Firebase ID token + `X-Org-Id`/`X-Branch-Id` headers; `src/lib/firebase.js` env-driven init
- **Backend** `backend/`: 25 controllers, ~110 endpoints; `FirebaseTokenFilter`→`OrgContextService` (org/branch scope, subscription gate); `RateLimitFilter`; `ProductionConfigValidator` (fail-fast prod)
- **Auth**: Firebase Email/Password → ID token → backend verifies via Admin SDK → MySQL memberships authoritative for org/roles
- **DB**: TiDB Cloud `gympro`; Flyway forward-only migrations; `ddl-auto=validate`

## Deployment

| Piece | Platform | Config |
|---|---|---|
| Frontend | Vercel | `frontend/vercel.json` — vite preset, `dist`, SPA rewrite, security headers; env: 6 `VITE_FIREBASE_*` + `VITE_API_BASE_URL` |
| Backend | Render | Docker `backend/Dockerfile` (Temurin 25, non-root, PORT-aware, TCP healthcheck); env: `DB_*`, `FIREBASE_SERVICE_ACCOUNT_JSON`, `CORS_ALLOWED_ORIGINS`, `APP_BASE_URL`, `SPRING_PROFILES_ACTIVE=production`, optional `MAIL_*`/`RAZORPAY_*` |
| Database | TiDB Cloud | schema `gympro`, TLS verified |
| Auth | Firebase | project `gym-management-1d3a8`, Email/Password provider |

## Maintenance quick reference

- Local setup: `OPERATIONS_AND_MAINTENANCE_GUIDE.md`
- Deploy/rollback: `PRODUCTION_DEPLOYMENT_RUNBOOK.md` + `ROLLBACK_AND_RECOVERY_PLAN.md`
- Env contracts: `backend/.env.example`, `frontend/.env.example`, `docs/deployment/BACKEND_ENVIRONMENT_VARIABLES.md`
- Tests: backend `mvn test` (287), frontend `vitest` (213), Firestore rules emulator (165); Playwright E2E specs exist in `frontend/e2e/` — require isolated backend + `E2E_*` credentials

## Known limitations (honest list)

1. Prod subscription plans EMPTY — subscriptions can't be purchased until seeded
2. Razorpay dormant — online payments disabled until keys + approval
3. SMTP unset — invite/expiry emails don't send
4. Render free tier — ~1min cold starts, 512MB RAM
5. No automated backups executed yet — runbook documented, pending approval
6. Plan quota limits (members/trainers/branches per plan) NOT enforced — `Organization.max_members` is stored but never checked at write time
7. `/api/notifications` backend feed unused by frontend UI
8. Membership renewal/cancel/refund are date-field edits, not dedicated workflows
9. No monitoring/alerting configured (health endpoint exists; add uptime ping)
10. Dev-dependency npm vulnerabilities (not shipped to prod)
11. Real-browser cross-browser pass not performed (Safari/Firefox untested)

## Ownership — actions ONLY you can do

1. Answer `OWNER_DECISION_REGISTER.md` (8 decision areas)
2. Run `OWNER_ACCEPTANCE_CHECKLIST.md` on production
3. Create/verify Vercel + Render + TiDB + Firebase accounts (done)
4. Provide Razorpay/SMTP credentials when wanted
5. Approve + verify first database backup
6. Rotate Firebase SA key (hygiene — file existed locally)

## Release classification

**CONDITIONALLY READY FOR CONTROLLED PRODUCTION** — code verified; awaiting owner decisions + acceptance test before real customer onboarding.
