# Production Readiness — Data Integrity Validation (V23/V24 gate)

Scope: validate the real TiDB environment and production data **before**
V23/V24 are allowed to run in production. Everything below is read-only
except the explicitly-marked recovery steps, which require authorization.

> ⚠️ Deploy trigger: backend deploys automatically on push to `main`
> (Git integration → Render → Flyway on boot). V21–V24 are already on `main`.
> If a deploy has run, check Render events immediately — see §5 for the
> failure signature and recovery.

## 1. Verify TiDB version and FK support

```sql
SELECT VERSION();
SHOW VARIABLES LIKE 'tidb_enable_foreign_key';
SHOW VARIABLES LIKE 'foreign_key_checks';
```

- FK constraints require TiDB **v6.6.0+** (experimental) — **v8.5.0+ GA**.
- `tidb_enable_foreign_key` must be `ON` (default since v6.6).
- If the cluster is older, V24 must NOT deploy — escalate.

## 2. Check Flyway migration state

```sql
SELECT version, description, success, installed_on
FROM gympro.flyway_schema_history
ORDER BY installed_rank DESC LIMIT 10;
```

- Expected latest success: `22` (or `21` if V22 hasn't deployed yet).
- A row with `success = 0` means a failed migration — see §5 before retrying.

## 3. Orphan diagnostics (read-only, production `gympro` schema)

Run every SELECT in `docs/audits/DB_AUDIT_REMEDIATION.md` §"Pre-deploy
diagnostics". **All must return 0.** Any non-zero count is an orphan that
will fail V24 — clean it with an approved, reviewed data fix first.

Highest-risk orphans to check first (most likely to exist in real data):

```sql
-- payments recorded/verified by users that no longer exist
SELECT COUNT(*) FROM payments p LEFT JOIN users u ON p.verified_by=u.id
 WHERE p.verified_by IS NOT NULL AND u.id IS NULL;
-- member_subscriptions backfilled in V11 pointing at deleted members/plans
SELECT COUNT(*) FROM member_subscriptions ms LEFT JOIN members m ON ms.member_id=m.id WHERE m.id IS NULL;
-- trainer user-links pointing at missing users
SELECT COUNT(*) FROM trainers t LEFT JOIN users u ON t.user_id=u.id
 WHERE t.user_id IS NOT NULL AND u.id IS NULL;
-- duplicate trainer profiles per user+org (blocks uq_trainers_user_org)
SELECT user_id, organization_id, COUNT(*) c FROM trainers
 WHERE user_id IS NOT NULL GROUP BY user_id, organization_id HAVING c > 1;
```

## 4. V23/V24 statement review (completed)

- **V23**: `MODIFY trainers.user_id VARCHAR(128)→VARCHAR(36)` + 5 indexes.
  Index-only otherwise; no data rewrite beyond the column type.
- **V24**: 30 `ADD CONSTRAINT … FOREIGN KEY` (all RESTRICT — no cascades)
  + `uq_trainers_user_org`. Verified statement-by-statement:
  - Every child column type/length matches its parent PK (`VARCHAR(36)`).
  - Every parent reference column is a PRIMARY KEY (index requirement met).
  - All constraint names are schema-unique (collision with `invoices`
    `fk_inv_*` was found and renamed to `fk_minv_*` during local validation).
  - Actor columns (`recorded_by`, `verified_by`, `suspended_by`,
    `invited_by`, `redeemed_by`, `created_by`, `performed_by`,
    `assigned_admin_id`, `key_sent_by`, `actor_id`, `approved_by`) are only
    ever written from `principal().uid()` — real `users.id` values.
  - `subscription_events.actor_id` is likewise always a uid or NULL.
- **Fresh-chain validation**: `gympro_it` was rebuilt from empty through
  all 24 migrations; 402 backend tests pass; `FkIntegrityTest` proves the
  new constraints reject orphans at the DB level.

## 5. Failure-mode analysis — partial DDL apply

**DDL is NOT atomic.** On both MySQL 8.4 and TiDB, each `ALTER TABLE` /
`CREATE INDEX` auto-commits independently; a multi-statement migration
that fails partway leaves earlier statements applied. This was observed
locally: the first V24 attempt created all `member_subscriptions` FKs,
then failed on the `member_invitations` name collision — a retry then
failed on `Duplicate foreign key 'fk_msub_org'`.

Consequences for production:

- If V24 fails at statement N, statements 1..N-1 **remain applied**.
- Flyway records `success = 0` for version 24 and **refuses subsequent
  migrations** until repaired.
- The app will not start (Flyway runs before the context loads) → deploy
  appears "failed"; the DB is left in a partially-constrained state that
  is still valid (extra FKs are harmless) but blocks redeploys.

### Recovery procedure (requires authorization)

1. Identify which FKs were applied:
   ```sql
   SELECT CONSTRAINT_NAME, TABLE_NAME FROM information_schema.TABLE_CONSTRAINTS
   WHERE CONSTRAINT_SCHEMA='gympro' AND CONSTRAINT_TYPE='FOREIGN KEY'
     AND CONSTRAINT_NAME IN ('fk_msub_org','fk_msub_branch','fk_msub_member',
       'fk_msub_plan','fk_msub_payment','fk_msub_created','fk_minv_org',
       'fk_minv_branch','fk_minv_member','fk_minv_trainer','fk_minv_invited_by',
       'fk_minv_redeemed','fk_pay_plan','fk_pay_msub','fk_pay_recorded',
       'fk_pay_verified','fk_members_user','fk_members_suspended',
       'fk_trainers_user','fk_subev_org','fk_subev_sub','fk_subev_actor',
       'fk_subpay_plan','fk_notif_org','fk_mov_from_branch','fk_mov_to_branch',
       'fk_mov_performed','fk_exp_approved_by','fk_oak_created_by',
       'fk_oak_redeemed_by','fk_onbr_conv','fk_onbr_admin','fk_onbr_keyby',
       'fk_onbe_actor');
   ```
2. **Preferred path — finish forward:** fix the root cause (orphans), then
   manually apply ONLY the missing `ALTER TABLE … ADD CONSTRAINT`
   statements from V24, then mark V24 applied:
   ```sql
   UPDATE flyway_schema_history SET success=1
    WHERE version='24' AND success=0;  -- only after ALL constraints verified present
   ```
   Verify count: expect 30 new FKs + `uq_trainers_user_org` index.
3. **Alternative — clean retry:** drop every applied V24 constraint
   (`ALTER TABLE … DROP FOREIGN KEY …` per the list above, plus
   `DROP INDEX uq_trainers_user_org ON trainers` if created), delete the
   `success=0` row, fix orphans, redeploy.
4. Never edit the V24 file or earlier migrations; recovery is data/DDL
   surgery + Flyway bookkeeping only.

## 6. Tenant & workflow isolation evidence (already tested)

- `RepositoryIsolationTest` — org/branch-scoped repository filtering.
- `PublicApiSecurityTest`, `OrgLeaveTest`, invitation/member/trainer
  controller suites — cross-org rejection, role gates, redeem security.
- `FkIntegrityTest` (new) — DB-level orphan rejection for the V24
  constraints, incl. `uq_trainers_user_org`.

Composite tenant FKs (`(child_id, organization_id)` → parent) remain a
documented future hardening — they need parent unique keys and a TiDB
FK-performance review; not part of V24.

## 7. Go / no-go checklist

- [ ] TiDB version ≥ v6.6 (prefer ≥ v8.5); `tidb_enable_foreign_key=ON`
- [ ] All 28 orphan diagnostics return 0 on production
- [ ] `flyway_schema_history` shows no `success=0` rows
- [ ] V23+V24 files reviewed (done — §4)
- [ ] Recovery procedure understood (§5)
- [ ] Deploy window chosen; Render deploy monitored live
- [ ] Post-deploy: `/api/health` 200, login + one org dashboard load,
      spot-check member/trainer/payment pages
