# Datasource Environment Safety — Hardening Report

**Date:** 2026-12-05
**Trigger:** Two incidents where `spring-dotenv` loaded `backend/.env` and a
production TiDB `DB_URL` silently replaced the localhost default — once running
Flyway V12 against production (failed, since repaired), once nearly doing so
again during a test run.

## 1. Configuration precedence (verified empirically)

Sources for `spring.datasource.url`, highest → lowest:

1. OS environment variables / test `DynamicPropertySource`
2. **Profile-specific `application-<profile>.yml`** (verified: `local` profile
   hardcoded URL overrode `.env`'s `DB_URL`)
3. `backend/.env` via `spring-dotenv` (4.0.0, auto-loaded, no config)
4. `application.yml` `${DB_URL:localhost default}` placeholder

Key finding: profile-specific YAML **beats** `.env`, but `.env` beats the
non-profile `application.yml` default — which is exactly why the incident
happened (no profile was active, so `.env` won over the localhost default).

## 2. Changes made

| File | Change |
|---|---|
| `backend/.../config/DatasourceSafetyGuard.java` | **New** `BeanPostProcessor` — validates the resolved `HikariDataSource` JDBC URL in `postProcessBeforeInitialization`, i.e. before HikariCP opens any socket and before the Flyway bean is created. Rules: TiDB Cloud host (`tidbcloud.com`) + non-`production` profile → `IllegalStateException`; `localhost`/`127.0.0.1`/`::1` + `production` profile → `IllegalStateException`; blank URL passes through to Spring's own failure. Never logs credentials or full URLs. |
| `backend/src/main/resources/application-local.yml` | **New** `local` profile with a hardcoded localhost datasource (deliberately not `${DB_URL}`-parameterized). Run: `SPRING_PROFILES_ACTIVE=local mvn spring-boot:run` |
| `backend/src/test/.../config/DatasourceSafetyGuardTest.java` | **New** — 6 unit tests covering every rule branch |
| `backend/.env.example` | Comment clarifying local dev must use localhost `DB_URL`; prod creds belong in Render env only |

No production configuration, environment variables, migrations, or data touched.

## 3. Verification results (all executed)

- **Incident reproduction blocked:** `mvn spring-boot:run` with the real
  `.env` (prod `DB_URL`) → context fails fast:
  `Unsafe datasource: JDBC URL points at a TiDB Cloud host but the
  'production' Spring profile is NOT active…` thrown at `dataSource` bean
  creation — **before** Hikari pool start and **before** Flyway. No
  production connection was attempted.
- **Local profile works:** `SPRING_PROFILES_ACTIVE=local mvn spring-boot:run`
  → Flyway log shows `jdbc:mysql://localhost:3307/gympro (MySQL 8.4)`, app
  started on :8090, connected to local Docker MySQL only.
- **Unit tests:** `DatasourceSafetyGuardTest` 6/6 — prod URL rejected without
  profile, allowed with `production`; localhost allowed normally, rejected
  under `production`; blank/null pass through; `127.0.0.1` loopback covered.
- **Integration regression:** `PublicApiSecurityTest` 7/7 on real local MySQL
  (`gympro_it` via `DynamicPropertySource`) — test datasource isolation intact,
  guard does not interfere.

## 4. Resulting safety model

- **Local dev:** `SPRING_PROFILES_ACTIVE=local` → guaranteed localhost DB,
  immune to `.env` contents.
- **Plain `mvn spring-boot:run` / `mvn test`:** if `.env` (or any source)
  resolves a TiDB Cloud URL without the `production` profile → immediate
  fail-fast, zero connections.
- **Tests:** `DynamicPropertySource` overrides (e.g. `gympro_it`) resolve
  localhost → unaffected; any test accidentally resolving a prod URL would
  fail at context startup.
- **Production:** requires BOTH `SPRING_PROFILES_ACTIVE=production` (the
  explicit opt-in; also activates `ProductionConfigValidator`) AND a
  non-localhost URL. Missing either → fail fast. Render deploy already sets
  the profile per `.env.example`.

## 5. Remaining risks / recommendations

- `backend/.env` still **contains production credentials** on this machine.
  The guard makes misuse non-destructive, but recommend moving prod creds out
  of the local `.env` (Render env only) at the owner's convenience.
- Guard detects the `tidbcloud.com` host marker. A future non-TiDB production
  host would need the marker list extended — currently there is exactly one
  production database.
- Guard covers the primary `DataSource` bean. A hypothetical second
  datasource bean of a different type (non-Hikari) would bypass it — none
  exists today.
- `spring-dotenv` precedence quirk (beats non-profile yml, loses to
  profile yml) is now documented; no library changes made.

## 6. Confirmations

No commits, pushes, deploys, restarts, migrations, seeds, or production
connections/queries were performed. All pre-existing uncommitted Round-17
changes preserved.
