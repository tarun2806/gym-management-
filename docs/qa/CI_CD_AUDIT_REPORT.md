# CI/CD Audit Report — Phase 6J

## `.github/workflows/ci.yml` (inspected)

Jobs: `backend` (Maven compile + test) and `validate` (frontend install, lint, vitest, build).
Obsolete Firebase Hosting deploy jobs were removed in an earlier phase — CI is **validate-only**.

## Deployment topology (verified)

- **Frontend**: Vercel Git integration — auto-deploys `main` → `gympro-taupe-ten.vercel.app`; `vercel.json` sets build/output/SPA-redirect/headers
- **Backend**: Render Git integration — Docker build from `backend/Dockerfile`; env vars in Render dashboard; health check `/api/health`
- **DB**: Flyway runs at app startup inside Render deploy — safe ordering (migrate → Hibernate validate → serve)

## Audit findings

| Area | Status |
|---|---|
| Secrets in CI logs | ✅ None — no secrets in workflow; env vars live in Vercel/Render dashboards |
| Auto-deploy on push | Frontend+backend auto-deploy `main` — intended; failed builds don't replace working deploys on Vercel/Render (atomic deploys) |
| Migration safety | Flyway forward-only V1–V8; `validate` on boot; no destructive ops |
| Rollback | Vercel/Render keep prior deployments — instant rollback via dashboard; DB migrations are forward-only (no auto-rollback — standard) |
| Build reproducibility | `package-lock.json` committed; Maven wrapper-less but `pom.xml` pinned; Dockerfile pins `maven:3.9-eclipse-temurin-25` + `eclipse-temurin:25-jre` |
| Health checks | Backend `/api/health`; Docker HEALTHCHECK TCP probe; Render health check configured |
| Env separation | dev `.env` local-only; prod via platform env vars; `backend/.env.example` documents contract |

## Gaps / recommendations

1. **No CI deploy gate** — backend deploys on every push to `main`. Consider branch protection + manual promote for production, or accept auto-deploy for demo stage.
2. **No dependency scanning in CI** — add OWASP dependency-check (Maven) + `npm audit --omit=dev` step.
3. **No E2E in CI** — Playwright suite exists but isn't wired into GitHub Actions (needs Firebase test creds as secrets — doable but deferred).
4. **No staging environment** — single prod; consider Vercel preview + Render staging before real launch.
5. `mvn` version not pinned in CI (uses setup-java default) — minor.
