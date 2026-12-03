# QA Master Report — Phase 6

Date: 2026-12-03 · Scope: full-stack production-readiness audit of GymPro (React/Vite frontend on Vercel, Spring Boot on Render, TiDB Cloud, Firebase Auth).

## Verdict: CONDITIONAL GO for controlled production release

The application is secure, functional, and tested. No critical defects found. Outstanding items are configuration/credential gaps and dev-dependency vulnerabilities that do not ship to production.

## Baseline (fresh, this session)

| Check | Result | vs Phase 4/5 |
|---|---|---|
| Backend `mvn test` | **108/108 PASS** | No regression |
| Frontend `vitest` | **113/113 PASS** | No regression |
| Frontend `npm run build` | PASS ~10.7s | Same |
| Frontend `lint` | 0 errors / 51 warnings | Same (pre-existing) |
| Playwright E2E | 67/67 previously verified on isolated `gympro_it`; suite intact, not re-run (needs E2E env) | Same |
| Live `/api/health` | 200 (after ~25–60s cold start) | Same |
| Git | clean, `main` synced at `40b63c0` | — |

## Security findings summary

- **Critical: 0 in production code.** 1 critical npm advisory (`websocket-driver`) is dev-only (firebase-tools/faye-websocket chain) — not in the shipped bundle.
- **High: 0.** 4 high npm advisories (`@grpc/grpc-js` via firebase/firestore + firebase-tools) — app uses only `firebase/auth`; Firestore/grpc code paths unused at runtime.
- Secrets: clean — git history scan shows no credentials ever committed; `.env*`/SA JSON gitignored.
- AuthN/Z, tenant isolation, CORS, rate limiting, prod fail-fast: all verified live + 108 tests.

## Performance (measured, production)

- Backend cold start: ~25–60s (Render free sleep wake) — known platform limit
- Warm `/api/health`: sub-second after wake; `/api/subscription/plans` similar
- Frontend bundle: main chunk 281 kB (88 kB gzip), firebase chunk 412 kB (124 kB gzip), largest lazy chunk DietPlans 337 kB (102 kB gzip) — reasonable; route-level code splitting present
- Local load tests (earlier): ~14k req/s health, ~290 req/s authenticated members @25–100 conns on local MySQL — production TiDB untested under load (free tier)

## Database reliability

- Flyway V1–V8 validated; schema at V8 on TiDB; Hibernate `validate` passes
- HikariCP pool default; `open-in-view=false`; V8 tenant indexes in place
- **Gap:** no documented backup/restore procedure — TiDB Cloud provider backups + proposed `mysqldump` runbook documented in DATABASE_RELIABILITY_REPORT

## CI/CD

- `.github/workflows/ci.yml`: validate-only (`backend` mvn test + `validate` frontend build/lint/vitest); obsolete Firebase Hosting deploy jobs removed earlier; deploys via Vercel/Render Git integration
- No secrets in CI logs; no auto-deploy of backend

## Outstanding issues (see KNOWN_ISSUES_AND_REMEDIATION)

1. Dev-dependency vulnerabilities (npm audit) — `npm audit fix` for websocket-driver; firebase major bump deferred (breaking)
2. `firebase@12.19.0` marked invalid vs `@firebase/rules-unit-testing@^6` expecting ^13 — dev-only mismatch
3. Empty prod subscription plans (owner must seed)
4. Razorpay/SMTP config-blocked
5. Cold-start UX on free tier
6. `/api/notifications` backend endpoint unused by frontend

## Files changed this phase

None — audit only. 9 reports created under `docs/qa/`.
