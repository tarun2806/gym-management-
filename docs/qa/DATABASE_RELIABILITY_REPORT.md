# Database Reliability Report — Phase 6G

## Verified

- **Engine**: TiDB Cloud (MySQL 8.0 wire-compatible), schema `gympro`, gateway `ap-southeast-1` (Singapore)
- **Migrations**: Flyway V1–V8 applied and validated on TiDB (verified live — "Successfully applied 8 migrations ... now at version v8"); `flyway_schema_history` present
- **Hibernate**: `ddl-auto=validate` passes — schema matches all entities
- **Pool**: HikariCP default; connects successfully; `open-in-view=false`
- **Indexes**: V8 tenant lookup indexes applied; org/branch/tenant FKs indexed
- **Transactions**: `@Transactional` on service write paths; JPA repositories
- **Constraints**: unique constraints on org subscription (one per org), member invitations, etc.; FK integrity enforced
- **Local dev DB**: separate `gympro` + `gympro_it` on Docker MySQL 8.4 — isolation maintained

## Backup / recovery

**Gap: no documented backup procedure.** TiDB Cloud provides provider-managed backups (retention per plan — verify in TiDB console). Proposed safe runbook (NOT executed against prod):

```bash
# Logical backup (run from a machine with DB creds, NOT committed anywhere)
mysqldump --single-transaction --routines --triggers \
  --ssl-mode=VERIFY_IDENTITY \
  -h gateway01.ap-southeast-1.prod.aws.tidbcloud.com -P 4000 \
  -u <user> -p gympro > gympro_$(date +%F).sql
# Store outside repo (e.g. encrypted cloud storage); never commit
```

Restore test should be performed against a scratch TiDB schema, never prod.

## Risks

- Free-tier TiDB (if on free plan): limited backup retention — verify plan
- No automated backup job configured — recommend scheduled `mysqldump` to object storage before real data onboard
- Flyway history is source-of-truth for schema; never edit applied migrations (policy enforced)

## Not tested

- Restore drill (requires isolated schema — recommend doing before launch)
- Failover behavior (TiDB Cloud managed)
