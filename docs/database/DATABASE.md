# GymPro Database Architecture

## Engine & compatibility

- **Production**: TiDB Cloud (MySQL-compatible).
- **Local dev / CI**: MySQL 8.4 via `backend/docker-compose.yml` (port 3307) and GitHub Actions service container.
- **Driver**: MySQL Connector/J via HikariCP; JDBC URL in `DB_URL`.
- All schema changes go through **Flyway** (`classpath:db/migration`, currently **V1–V27**). Hibernate runs `ddl-auto: validate` — it verifies the schema matches the entities but never creates or alters tables.

## Migration conventions

- Files: `V<n>__<snake_case_description>.sql`, strictly increasing versions.
- **Applied migrations are immutable** — never edit, rename, reorder, or delete V1–V27; production checksums would fail.
- New changes are new versioned migrations only. Prefer additive `ALTER TABLE ... ADD COLUMN` with `NULL` or safe defaults (TiDB-safe).
- `V24__db_foreign_keys.sql` added the FK constraints that V1–V22 left implicit; all FKs are `RESTRICT` (no cascading deletes).

## Core domain model

```
organizations ──< branches
organizations ──< organization_memberships >── users        (role per org: owner/admin/manager/trainer/staff/member)
users ──< members (user_id link)          members ──< member_subscriptions >── membership_plans
trainers (user_id + org link)            member_subscriptions >── payments
payments ──< invoices (payments.invoice_id)   invoices belong to org/branch (+ optional member)
expenses, payroll_entries                org/branch scoped finance tables
attendance, gym_classes, class_bookings   branch-scoped operations
equipment, products, stock_movements      inventory
workout_plans, diet_plans, pt_packages, pt_sessions   training
subscription_plans, organization_subscriptions, subscription_payments, subscription_events   platform billing
onboarding_requests, owner_activation_keys, member_invitations   onboarding
notifications, settings, system_logs      cross-cutting
```

## Entity relationship diagram (verified against V1–V27 + JPA entities)

Only relationships confirmed by foreign keys (V24) or explicit ID columns in migrations/entities are shown. Tables without drawn lines still carry `organization_id`/`branch_id` scoping columns.

```mermaid
erDiagram
    organizations ||--o{ branches : has
    organizations ||--o{ organization_memberships : ""
    users ||--o{ organization_memberships : ""
    users ||--o{ members : "user_id (portal link)"
    users ||--o{ trainers : "user_id"
    organizations ||--o{ members : ""
    branches ||--o{ members : ""
    members ||--o{ member_subscriptions : has
    membership_plans ||--o{ member_subscriptions : ""
    payments ||--o{ member_subscriptions : "payment_id"
    organizations ||--o{ member_subscriptions : ""
    branches ||--o{ member_subscriptions : ""
    users ||--o{ member_subscriptions : "created_by"
    membership_plans ||--o{ payments : "plan_id"
    member_subscriptions ||--o{ payments : "member_subscription_id"
    users ||--o{ payments : "recorded_by / verified_by"
    invoices ||--o{ payments : "invoice_id (settlements)"
    organizations ||--o{ member_invitations : ""
    branches ||--o{ member_invitations : ""
    members ||--o{ member_invitations : ""
    trainers ||--o{ member_invitations : ""
    users ||--o{ member_invitations : "invited_by / redeemed_by"
    organizations ||--o{ notifications : ""
    branches ||--o{ stock_movements : "from/to_branch_id"
    users ||--o{ stock_movements : "performed_by"
    users ||--o{ expenses : "approved_by"
    users ||--o{ owner_activation_keys : "created_by / redeemed_by"
    users ||--o{ onboarding_requests : "assigned_admin_id / key_sent_by"
    onboarding_requests ||--o{ onboarding_requests : "converted_request_id"
    onboarding_requests ||--o{ onboarding_request_events : ""
    users ||--o{ onboarding_request_events : "actor_id"
    organizations ||--o{ subscription_events : ""
    organization_subscriptions ||--o{ subscription_events : ""
    users ||--o{ subscription_events : "actor_id"
    subscription_plans ||--o{ subscription_payments : ""
```

## Tenant & branch isolation

- Every tenant-owned table carries `organization_id` (and usually `branch_id`) as a plain column — there are **no JPA `@ManyToOne` associations**; isolation is enforced in `OrgContextService` + scoped repository queries, with DB FKs (V24) as the integrity backstop.
- `X-Org-Id` / `X-Branch-Id` request headers select scope; `OrgContextService.requireFinance` restricts finance data to `org_owner`/`org_admin`.
- `payroll_entries` uniqueness: `(employee_id, period_start, period_end)`.

## Financial tables

- **`payments`** — member/subscription money movement. Statuses: `pending`, `completed`, `failed`, `refunded`, `cancelled`. V25 added `cancelled_at/by/reason`; V26 added `invoice_id` linking invoice settlements. Completed payments are the revenue source of truth.
- **`invoices`** — billed documents; totals computed server-side; status derived at read time (`draft/unpaid/partially_paid/paid/overdue/cancelled`). Settled via `payments` rows (`type=invoice`) — counted once, never as independent revenue.
- **`expenses`** — operating costs. Approval `status` (`pending/approved/rejected`) is separate from derived `payment_status`; V27 added due/paid dates, cancellation audit, recurring flags.
- **`payroll_entries`** — staff costs. V27 added allowances/overtime/advance adjustments, payment method/reference, `paid_by`. Counted in P&L only when `status=paid`.

## Audit & transactions

- `system_logs` records sensitive mutations (payment cancel/verify, expense pay/cancel, payroll pay, admin actions).
- Cancellation always preserves the row and stamps `cancelled_at/by/reason` — records are never hard-deleted once financial.
- Payroll period uniqueness and payment idempotency are enforced at DB level.

## Backup & recovery

- `scripts/backup-db.sh` / `restore-db.sh` (mysqldump-based); `scripts/backup-firestore.mjs` for legacy Firestore data.
- TiDB Cloud provides point-in-time recovery — confirm backup schedule in the TiDB console.
- See `docs/operations/TIDB_DISASTER_RECOVERY_RUNBOOK.md` and `docs/release/DATABASE_BACKUP_AND_RESTORE_RUNBOOK.md`.

## Schema status

- **Current production schema**: V1–V27, all applied via Flyway on backend startup.
- **Local changes**: none pending — working tree matches `origin/main` (`5640c4b`).
- **Proposed future** (not implemented): refund/reversal workflow columns, recurring-expense scheduler tables, SQL-level financial aggregation.
