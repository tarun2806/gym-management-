# Production Flyway V12 Failed Migration — Recovery Report

**Date:** 2026-12-05
**Verdict: `REPAIR COMPLETED — MIGRATIONS NOT APPLIED`**

## 1. Incident summary

A local plan-seeding attempt loaded `backend/.env` via `spring-dotenv`, which
supplied the **production TiDB** datasource instead of the intended local
MySQL. Flyway ran `V12__subscription_monthly_price.sql` against production and
failed with TiDB error 1072 — the original script attempted `ADD COLUMN` and
`ADD INDEX` on that column in a single `ALTER TABLE`. The migration has since
been rewritten with split statements (uncommitted, in working tree).

## 2. Verified production database identity

- Database: `gympro`
- Server: TiDB Serverless, `8.0.11-TiDB-v8.5.3-serverless`
- Endpoint: `gateway01.ap-southeast-1.prod.aws.tidbcloud.com:4000`
- Credentials: sourced from `backend/.env` at runtime; never printed or stored.

## 3. Initial Flyway history state (pre-repair, read-only)

| rank | version | description | success |
|---|---|---|---|
| 11 | 11 | phase6 reliability | 1 |
| 12 | 12 | subscription monthly price | **0 (failed)** |

- Exactly one failed row: V12, script `V12__subscription_monthly_price.sql`.
- V13 absent — never reached.
- No other failed migrations; max installed rank = 12, total rows = 12.

## 4. Actual production schema inspection

Read-only `SHOW COLUMNS` / `SHOW INDEX` verification:

- `subscription_plans`: **no** `monthly_price`, **no** `code`, no
  `uq_plan_code` index — V12 changes were **not** partially applied.
- `subscription_payments`: **no** `billing_interval` column.
- Row counts: `subscription_plans` = 0, `subscription_payments` = 0.
- No production data existed to be affected.

## 5. Repair eligibility checks — all passed

- [x] Production identity verified (TiDB `gympro`, v8.5.3 serverless)
- [x] Exactly one failed V12 row; V11 successful; V13 unapplied
- [x] No unrelated failed migrations
- [x] No partial V12 schema changes
- [x] Corrected V12 file present with TiDB-compatible split `ALTER`s
- [x] No production data changes required
- [x] Repair restricted to explicitly verified datasource

## 6. Repair execution

- Tool: Flyway 11.7.2 (same version as the application's dependency) invoked
  via its Java API in a standalone program — **not** via Spring Boot startup,
  so no `migrate` could run and `PlanSeedRunner` was never started.
- Locations: `classpath:db/migration` from `backend/target/classes`.
- Datasource: explicit JDBC URL + credentials from `backend/.env`; no
  application context, no `.env`-driven surprises beyond the intended prod
  target.
- Operation: `flyway.repair()` only. Output:
  `Successfully repaired schema history table gympro.flyway_schema_history`.

## 7. Post-repair verification (read-only re-query)

- Failed V12 row **removed** from `flyway_schema_history` (Flyway repair
  deletes failed entries).
- `max(installed_rank)` = 11, total rows = 11 — **no migration was applied**.
- V11 remains `success=1`; V13 remains unapplied; zero rows with `success=0`.
- `subscription_plans` / `subscription_payments` schemas unchanged
  (verified pre-repair; repair performs no DDL).
- `subscription_plans` = 0 rows, `subscription_payments` = 0 rows — unchanged.

## 8. Safety confirmations

- **No migration was applied** — `flyway migrate` was never invoked.
- **No seed ran** — `PlanSeedRunner` never executed against production.
- **No deployment or restart** of any production service.
- **No production schema or business-data writes** — the only write was the
  authorized repair of the failed history row.
- No commits, pushes, merges, or releases.
- No credentials appear in this report or command output.

## 9. Remaining actions (owner / future deploys)

1. The corrected V12 will apply automatically on the next production deploy
   (Flyway migrate at startup). It is additive and TiDB-safe.
2. V13 (`onboarding_requests`) is uncommitted and unapplied — it will apply on
   the same deploy once committed.
3. `subscription_plans` is empty in production — plans must be seeded via the
   new `PlanSeedRunner` (`APP_PLANS_SEED_ENABLED=true`) in a controlled step
   after deploy, or via the Platform Admin UI.
4. Consider guarding local runs: `backend/.env` contains the production
   datasource and `spring-dotenv` loads it silently — local `mvn spring-boot:run`
   / tests that don't override `spring.datasource.url` will hit production.
   Recommend renaming local overrides or adding a dotenv guard before the next
   local boot.
