# Database Backup & Restore Runbook — Phase 7E

## Status: PROCEDURE DOCUMENTED — **NO BACKUP EXECUTED YET** (pending owner approval + first drill)

## Backup procedure (TiDB Cloud, MySQL-compatible)

Prereqs: `mysqldump` client (MySQL 8.4 client tools), TiDB `DB_USER`/`DB_PASSWORD` with SELECT/LOCK TABLES, network access to gateway.

```bash
# 1. Export (logical, consistent snapshot)
mysqldump --single-transaction --quick --routines --triggers \
  --ssl-mode=VERIFY_IDENTITY \
  --host=gateway01.ap-southeast-1.prod.aws.tidbcloud.com --port=4000 \
  --user=<DB_USER> --password=<DB_PASSWORD> \
  gympro > "gympro_$(date +%Y%m%d_%H%M).sql"

# 2. Compress + encrypt at rest
openssl enc -aes-256-cbc -pbkdf2 -in gympro_*.sql -out gympro_*.sql.enc
shred -u gympro_*.sql   # remove plaintext

# 3. Store OFF-REPO (encrypted object storage / external drive)
# NEVER commit .sql/.enc files — .gitignore covers backups/ but keep them out entirely
```

## Restore procedure (ISOLATED TEST ONLY until approved)

```bash
# Restore into a SCRATCH schema, never prod:
mysql --ssl-mode=VERIFY_IDENTITY -h <tidb-host> -P 4000 -u <user> -p \
  <target_scratch_db> < gympro_decrypted.sql
# Verify: table count, flyway_schema_history = V8, row counts on key tables
```

## Policy recommendations (owner to approve)

- Frequency: daily (TiDB free tier may limit; manual weekly minimum)
- Retention: 30 days local + monthly archive
- Storage: encrypted object storage (NOT the repo, NOT the DB host)
- Responsible: owner
- First drill: restore latest backup into scratch schema BEFORE real customer data

## TiDB Cloud native backups

Check TiDB Cloud console → cluster → Backup — provider-managed backups may already exist per plan. Verify retention window; complement with logical dumps for portability.

## Verification checklist before declaring "backup ready"

- [ ] At least one `mysqldump` completed without error
- [ ] File decrypts and imports into scratch schema
- [ ] Row counts match source on spot-check tables
- [ ] `flyway_schema_history` shows V1–V8 in restored copy
- [ ] Restore time measured and documented
