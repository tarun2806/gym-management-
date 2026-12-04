# TiDB Disaster Recovery Runbook

Purpose: verify backup/PITR readiness and perform a safe restore test.
**All console steps marked [OWNER] require TiDB Cloud console access — the
agent has no credentials and must not request them in chat.**

## 1. Verify automated backups [OWNER — TiDB Cloud Console]

1. Open TiDB Cloud → cluster → **Backups** tab.
2. Confirm **Automatic backup** is enabled and note:
   - Frequency (daily recommended for staging).
   - Retention period (record actual value).
   - Latest successful backup timestamp — must be < 24h old.
3. Record findings in `STAGING_ACCEPTANCE_CHECKLIST.md`.

## 2. Verify point-in-time recovery (PITR)

1. Same console → **PITR** / **Restore** section.
2. Confirm PITR is available for the cluster plan (Serverless may have
   limited PITR — check the "Restorable time range" shown).
3. Record the earliest restorable timestamp.

## 3. Define RPO / RTO targets (proposed — owner approves)

| Metric | Proposed target | Basis |
|---|---|---|
| RPO | ≤ 24h (daily backup) or PITR window if enabled | Financial + attendance data |
| RTO | ≤ 4h | Render redeploy + TiDB restore + smoke test |

## 4. Non-production restore test [OWNER or agent with staging creds]

1. In TiDB console, restore the latest backup to a **new** cluster/schema
   (never restore over production).
2. Point a local/staging backend at the restored DB via `DB_URL` env var.
3. Start backend; confirm:
   - Flyway `validate` passes (schema matches migrations V1–V11).
   - Hibernate `ddl-auto=validate` starts cleanly.
   - `/api/health` returns OK.
   - Spot-check row counts: `organizations`, `members`, `payments`,
     `attendance`, `member_subscriptions`.
4. Document result + timestamps. Do **not** run against production data
   destructively.

## 5. Pre-migration snapshot rule

Before applying V9–V11 (or any new migration) to production:
- [OWNER] Take a manual on-demand backup in TiDB console.
- Record backup ID + timestamp in the release notes.

## 6. What the agent verified without credentials

- Migrations V1–V11 are additive/forward-only; `flyway_schema_history`
  tracks them; `ddl-auto=validate` will fail loudly on drift (safe).
- No destructive operations exist in application code paths.
