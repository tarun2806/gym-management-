# Round 13 — Phase 7: Database & Feature Integrity Audit

Date: 2026-12-05 · Verdict: **CONDITIONAL PASS** — schema/migrations/entities are consistent and transaction/idempotency design is sound; one P2 defect class found and fixed (FK-blocked deletes returned 500). Conditional only because 7 `@SpringBootTest` tests could not run (no local DB — Docker daemon down); everything else verified.

## Scope inspected

- All 11 Flyway migrations (V1–V11, 628 lines SQL) — full read
- All 31 JPA entities (`@Table` ↔ migration table names — exact 1:1 match) + repository scan for org-scoping
- Write-path transaction audit: `@Transactional` on 12 classes/23 sites; payment idempotency; webhook HMAC; activation-key atomic redeem
- Delete paths: MemberController, OrgController (branch + org)
- Frontend↔DB trace for diet plans (`org_id:"default-org"` finding resolved)
- `MigrationImportRunner` — `@ConditionalOnProperty(migration.import-dir)`, cannot run in prod accidentally

## Migration findings — PASS

- Ordering/naming clean V1→V11; all additive/forward-only; no destructive ops; no historical edits needed.
- V1: 24 tables, consistent `VARCHAR(36)` IDs, FKs on all tenant columns, org-scoped indexes present (`idx_*_org`, composite org+status/expiry/checkin), unique constraints correct (`uq_invoice_number(org,number)`, `uq_payments_razorpay`, `uq_payroll_period`, `uq_equipment_serial(org,serial)`).
- V2–V11 verified: dedup index on bookings, JSON columns, activation keys (hash-only + unique), member_invitations evolution, subscription suite (4 tables, `uq_org_subscription`), tenant lookup indexes, payment hardening, idempotency unique index (NULL-safe semantics correct for MySQL), `member_subscriptions` backfill (UUID() ids, CASE status — correct).
- No `ON DELETE CASCADE` anywhere — intentional RESTRICT; surfaced the P2 below.

## Entity/repository findings — PASS

- 31 entities ↔ 31 tables, 1:1. `ddl-auto=validate` + `open-in-view=false` already enforced.
- All business repositories org-scoped (`findByOrganizationId*`/`Page` variants); only unscoped queries are platform-admin surfaces (subscription plans, activation keys) and user/notification lookups — all appropriate.
- `passwordHash @JsonIgnore` confirmed.

## Transaction & consistency — PASS

- `@Transactional` on org create/delete, owner registration, subscription service, payroll, class booking, invitation redeem, member writes, payment create.
- **Payments**: `Idempotency-Key` header/body → `(organization_id, idempotency_key)` unique index + `request_hash` payload fingerprint → replay with different payload → 409; concurrent create race handled.
- **Razorpay webhook**: raw-body HMAC verify, `razorpay_payment_id`/`order_id` unique → idempotent replays; `SubscriptionService` has explicit "already processed" guard.
- **Activation keys**: SHA-256 hash-only storage, atomic `redeem()` returns 0 on race → 409, expiry+revocation checked.
- **Org timezone**: `orgZone()` used for attendance "today", check-in/out timestamps, member expiry — Asia/Kolkata fallback.

## Feature traceability — PASS

49 frontend API paths (Phase 3/4) all resolve to real endpoints; diet plans confirmed wired: `PlanController /api/diet-plans` GET/POST/DELETE + member self-view. **`org_id:"default-org"` confirmed dead** — present only in the local display object in `DietPlans.jsx`, never sent (`savePlan` sends an explicit whitelist body). Removed as P4 cleanup.

## Defects found & fixed

| Sev | Finding | Fix |
|---|---|---|
| **P2** | Hard deletes on FK-referenced rows → `DataIntegrityViolationException` → HTTP 500: member delete (attendance/payments/bookings/invoices/PT refs), branch delete (members/attendance/payments/etc.), org delete (all business tables) | Catch `DataIntegrityViolationException` → **409 CONFLICT** with clear message in `MemberController.delete`, `OrgController.deleteBranch`, `OrgController.deleteOrganization` (@Transactional → clean rollback, no partial state) |
| P3 | Membership-add `existsById`→`save` race → PK violation → 500 | Same catch → 409 in `AdminController.addMember` |
| P4 | Dead `org_id:"default-org"` + stale TODO in DietPlans.jsx | Removed (field never transmitted) |

Soft-delete semantics: none implemented — deletes are hard; now they fail cleanly (409) rather than corrupting. Whether members/orgs *should* be soft-deleted is a product decision — open question, not a defect.

## Regression tests added

`DataIntegrityTest` — 5 tests: member-delete-with-history→409, clean member delete→204, branch-delete-with-dependents→409, org-delete-with-records→409, membership-add race→409. **5/5 pass.**

## Test results (executed this session)

- `mvn test -Dtest=DataIntegrityTest` → **5/5 PASS**
- `mvn test` (full) → **187 tests: 180 pass, 7 errors — all `@SpringBootTest` context failures: `Communications link failure` to MySQL. Docker daemon not running → local DB unavailable. BLOCKED, not a code regression** (unit suite 180/180 green; these tests require live DB and passed in CI previously).
- `cd frontend && npx vitest run` → **113/113 PASS**
- `npm run build` → **PASS**

## Remaining risks / open questions

- `organization_memberships` lacks a standalone `organization_id` index (unique key leftmost is `user_id`) — `findByOrganizationId` scans; fine at current scale, P4 perf note.
- Many tables lack `updated_at`; audit trail relies on `system_logs` — acceptable.
- `notifications.organization_id` has no FK — P4.
- Live-DB integration of the new 409 paths verified by unit tests only; real FK behavior confirmed by schema (no cascades).
- Org/branch hard delete remains unavailable once business data exists — intended? Documented; product decision.

## Safety statement

No production data, config, or infrastructure modified. No commits/pushes/deploys. No secrets exposed. Docker was not started (daemon down); no staging created.
