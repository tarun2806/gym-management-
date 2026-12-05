# Round 13 — Phase 8: CI/CD, Infrastructure & Reliability Audit

Date: 2026-12-05 · Verdict: **PASS** (with noted supply-chain residual) — CI is sound, infra configs are correct, reliability posture good; three small confirmed defects fixed.

## Deployment topology (verified from repo)

```
Browser → Vercel (frontend/dist, SPA rewrite, security headers)
        → Render (backend Dockerfile, Java 25, /api/health check)
        → TiDB Cloud MySQL (JDBC, TLS enforced by prod validator)
        → Firebase Auth (ID-token verify, project-pinned)
        → Razorpay (HMAC webhook, dormant until keys set)
```
`netlify.toml` confirmed obsolete → **removed** (no CI/deploy references; `frontend/vercel.json` + `firebase.json` hosting are the real configs).

## CI/CD — `.github/workflows/ci.yml` (only workflow)

| Job | Trigger | Steps | Assessment |
|---|---|---|---|
| `backend` | push main/develop, PR→main | checkout, setup-java 25 temurin + maven cache, MySQL 8.4 service on :3307 (health-checked), `mvn -B test` | ✅ Real DB integration in CI — the 7 `@SpringBootTest`s pass here |
| `validate` | same | setup-node 22 + npm cache, `npm ci`, lint, vitest, `npm audit --audit-level=critical`, Firestore rules emulator tests, `npm run build` | ✅ Covers all gates; critical-only audit is reasonable |

No deploy workflow — deploys via Vercel/Render git integration (external). No secrets in workflows, no permission blocks needed (read-only checkout default). No obsolete references.

## Infrastructure findings

- **`backend/Dockerfile`**: multi-stage, non-root `gympro` user, `MaxRAMPercentage=75`, TCP healthcheck, `EXPOSE 8080` + `PORT` env — correct for Render.
- **`docker-compose.yml`**: local MySQL 8.4 on :3307 matching dev default — fine.
- **`application.yml`**: dev-safe defaults; `ddl-auto=validate`, `open-in-view=false`, Flyway on. Prod safety enforced by `ProductionConfigValidator` (fail-fast on `production` profile: Firebase creds, non-localhost CORS without wildcards, non-localhost DB_URL, mandatory TLS `VERIFY_IDENTITY`/`verifyServerCertificate`).
- **Secrets**: `backend/firebase-service-account.json` exists locally but is gitignored + untracked (`git ls-files` clean — only `.env.example` templates tracked). `.gitignore` covers `.env*`, keys, backups.
- **`firebase.json`**: hosting config for `frontend/dist` exists as an alternate deploy target — unused but harmless (P4 note).

## Defects found & fixed

| Sev | Finding | Fix |
|---|---|---|
| **P2** | `/api/health` returned `{"status":"ok"}` unconditionally — Render health check would keep routing traffic to an instance whose DB was down | `MeController.health()` now runs `SELECT 1` via `JdbcTemplate` → **503 `unavailable`** on DB failure. Regression: `InfrastructureReliabilityTest` (2 tests) |
| P3 | Dead Firestore client init: `getFirestore(app)` + `Timestamp` import pulled `@firebase/firestore` → vulnerable `@grpc/grpc-js@1.9.16` into the runtime bundle, for a `db` export **nothing imports** | Removed `getFirestore`/`db` from `firebase.js`, removed `Timestamp` instanceof check in `dates.js` (`"seconds" in value` duck-type already covers it). **firebase chunk: 412 KB → 107 KB** |
| P4 | `netlify.toml` obsolete duplicate of `vercel.json` | Deleted (verified: zero references in CI/configs/docs-as-live) |

## Supply-chain findings

- `npm audit --omit=dev`: **4 high** — all `@grpc/grpc-js ≤1.13.5` via `@firebase/firestore`. Runtime exposure now eliminated (Firestore unused client-side); packages remain in `node_modules` for rules-unit-testing only. CI audit gate is `--audit-level=critical` → does not fail; residual is dev-only.
- **Dependency mismatch (P3, reported not fixed):** `@firebase/rules-unit-testing@^6.0.0` requires `firebase@^13` but project pins `firebase@^12.7.0` (installed 12.19.0) → `npm ls` reports invalid/deduped. Fixing requires a firebase major bump — deferred, needs dedicated regression pass.
- pom.xml: Spring Boot 3.5.6, Java 25, firebase-admin 9.4.3, razorpay 1.4.8 — consistent; testcontainers deps present but unused by tests.

## Runtime reliability

- Rate limiting on auth-adjacent endpoints (owner key, register, invite redeem, payment verify) — in-memory fixed window, XFF only from configured proxies. ✅
- `MembershipExpiryScheduler`: hourly, `@Transactional`, per-org timezone, idempotent (only `Active`→`Inactive`). ✅
- Firebase Admin init fail-closed; webhook HMAC; payment idempotency (Phase 7). ✅
- Frontend `api.js`: `AbortSignal.timeout(20000)` on every call. ✅
- P4 notes: no graceful-shutdown config; HikariCP defaults (no explicit pool tuning); health is liveness+readiness combined (no separate probes).

## Docker / blocked tests

Docker daemon **DOWN** (`docker info` fails) → the 7 `@SpringBootTest` tests (`RepositoryIsolationTest` ×2, `PublicApiSecurityTest` ×5) remain **BLOCKED** locally. They are plain `@SpringBootTest` (no Testcontainers — deps unused); CI runs them green against its MySQL service. Phase 7 status unchanged; rerun when Docker is available.

## Test results (executed)

- `mvn test -Dtest='InfrastructureReliabilityTest,DataIntegrityTest'` → **7/7 PASS** (after `mvn clean` — earlier failure was stale incremental compile, not a code issue)
- Frontend `npx vitest run` → **113/113 PASS** · `npm run lint` → **0 errors, 51 warnings** · `npm run build` → **PASS** (firebase chunk 412→107 KB)

## Files changed

`frontend/src/lib/firebase.js`, `frontend/src/utils/dates.js`, `backend/src/main/java/com/gympro/api/auth/MeController.java`, deleted `netlify.toml`, new `InfrastructureReliabilityTest.java`, this report, tracker line.

## Remaining risks

- firebase@12 vs rules-unit-testing@6 peer mismatch — dev-only, needs planned major bump.
- grpc-js vulnerable version still in node_modules (test-only path now).
- 7 DB-integration tests unverifiable locally until Docker is running (CI covers them).
- `firebase.json` hosting block is an unused alternate deploy path — harmless.

No commits/pushes/deploys. No production data/config/infra modified.
