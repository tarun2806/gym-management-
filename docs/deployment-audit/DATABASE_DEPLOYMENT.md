# Database Deployment

## Engine & version
MySQL **8.4 LTS** required (docker-compose pins `mysql:8.4`; Flyway warns on newer majors). Externally hosted MySQL is fully supported — the app only needs a reachable JDBC endpoint.

## Schema
29 tables (`SHOW TABLES` verified): users, organizations, organization_memberships, branches, membership_plans, trainers, members, classes, class_bookings, attendance, payments, invoices, expenses, payroll_entries, workout_plans, diet_plans, pt_packages, pt_sessions, equipment, products, stock_movements, settings, system_logs, notifications, member_invitations, owner_activation_keys, subscription_plans, organization_subscriptions, subscription_payments, subscription_events.

Migrations: Flyway `V1__init.sql` … `V8__tenant_lookup_indexes.sql` — **auto-applied on every backend boot**. Never edit applied migrations; add V9+ for changes.

## Connection config
- `spring.datasource.url=${DB_URL:jdbc:mysql://localhost:3307/gympro?...}` — `application.yml:26`
- HikariCP defaults (max 10 conns) — adequate for single instance; raise via `spring.datasource.hikari.*` if needed
- `ddl-auto: validate`, `open-in-view: false` — entity/schema drift fails fast at boot (good)

## Production requirements
1. **TLS**: prod `DB_URL` must use verified TLS (`useSSL=true&requireSSL=true` + CA or `verifyServerCertificate=true` with the provider's cert). Never ship `verifyServerCertificate=false` as default.
2. **Dedicated schema**: create a fresh empty schema (e.g. `gympro`) on the hosted instance — Flyway builds it. **Never** import Fitness Den data; seed only demo org via owner-registration + activation key.
3. **Restricted access**: DB user scoped to the single schema; no root creds; IP allowlist if the provider supports it (Render outbound IPs are dynamic — prefer TLS+credentials over IP allowlists).
4. **Backups**: provider daily backups + periodic `scripts/backup-db.sh` dumps to off-site storage; test a restore before launch.
5. **Isolation**: dev=`gympro`, E2E=`gympro_it`, prod=hosted schema — three separate databases, never shared.

## Provider fit (verified)
- **Enzonic** free MySQL 8.4 — $0, no card, TLS, daily backups (1-day retention), 3 GB/db, scales to zero after 5 min idle, US region. Demo-grade.
- **Aiven** MySQL Developer — $5/mo, 8 GB, always-on, daily backups. Launch-grade budget option.
- Render has **no MySQL** (Postgres/KeyValue only). Railway/others have MySQL but card/trial constraints.
