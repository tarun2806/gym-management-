# Round 5 — Firestore Collection Inventory & MySQL Mapping

Date: 2026-12-04 · Commit: `84cc654` + working-tree fix · Auditor: Devin

## Firestore collection inventory (from owner inspection + code audit)

| Collection | Fields observed | Client usage | Backend usage | Required? | MySQL destination |
|---|---|---|---|---|---|
| `users/{uid}` | email, username, role(user/owner), created | none | none (token verify only) | Legacy only | `users` (id,email,username,status,platform_admin…) — **no role column by design** |
| `settings/gym_info` | gymName,address,capacity,openTime,closeTime,website | none | none | Data exists | `settings` key `{orgId}:gym_info` (JSON) |
| `settings/app_preferences` | currency,dateFormat,language | none | none | Data exists | `settings` key `{orgId}:app_preferences` (JSON) |
| `membership_plans` | name,price,duration,features,status | none | none | Data exists | `membership_plans` (org-scoped) |
| `members`,`attendance`,`classes`,`class_bookings`,`trainers`,`equipment`,`payments`,`workout_plans`,`diet_plans`,`system_logs`,`branches`,`organizations`,`organization_memberships` | unknown/legacy | none | none | No evidence of use | respective MySQL tables (all exist, org-scoped) |

## Backend Firestore usage
- **None.** No Admin SDK Firestore client calls anywhere. `MigrationImportRunner` consumes JSON export files from `MIGRATION_IMPORT_DIR` only.
- Firebase Admin SDK = ID-token verification only.

## Frontend Firestore usage
- **None for data.** `lib/firebase.js` exports `db` but nothing imports it; `utils/dates.js` imports `Timestamp` for a legacy `instanceof` check only.

## MySQL table inventory (entities, all org-scoped)
users, organizations, organization_memberships, branches, members, member_subscriptions, membership_plans, payments, invoices, attendance, trainers, gym_classes, class_bookings, equipment, products, stock_movements, workout_plans, diet_plans, pt_packages, pt_sessions, payroll_entries, expenses, notifications, system_logs, settings, subscription_plans, organization_subscriptions, subscription_payments, subscription_events, owner_activation_keys, member_invitations, org_invitations — **32 entities / V1–V11 migrations**.
