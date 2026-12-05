# GymPro — Round 5: Firestore Data Migration & Production Reconciliation

Date: 2026-12-04 · Commit: `84cc654` · Auditor: Devin · DB access: read-only JDBC (TiDB `gympro`)

## 1. Executive summary

**Firestore contains live-looking application data that has NOT been migrated to MySQL.** The Spring Boot + MySQL path is fully built and the app never reads Firestore for business data — so the new deny rules break nothing functionally — but the Firestore-only records (gym settings, app preferences, 3 membership plans) currently have **no MySQL counterpart** and will appear empty/default in the app until recreated or migrated.

The production `gympro` schema is fully migrated (Flyway V1–V11, all `success=1`) but contains **zero organizations, zero memberships, zero branches, zero business data** — only 2 verified user rows. This database is effectively pre-production/fresh, not an established tenant dataset.

## 2. Firestore usage audit

### Frontend (`frontend/src`)
- **Zero business-data Firestore operations.** Only imports: `getAuth`/`getFirestore` init in `lib/firebase.js`, and `Timestamp` (type check only) in `utils/dates.js`. `db` is exported but **never imported** anywhere.
- All data flows through `lib/api.js` → Spring Boot REST API.

### Backend (`backend/src`)
- **No live Firestore reads/writes.** `MigrationImportRunner` is a one-shot importer that reads **JSON export files** from `MIGRATION_IMPORT_DIR` (disabled when unset) — it does not call Firestore. Other "firestore" mentions are comments only.
- Firebase Admin SDK is used **only for ID-token verification** (`FirebaseAuthProvider`, `FirebaseTokenFilter`) — unaffected by Firestore rules.

### Firestore collections observed in production (per owner inspection)
| Collection | Docs | MySQL counterpart | Migrated? |
|---|---|---|---|
| `users/{uid}` | user profiles, `role` ∈ {user, owner} | `users` table | **Partial** — MySQL has 2 users; `role` has **no MySQL column** (roles live in `organization_memberships`, currently 0 rows) |
| `settings/gym_info` | gym name/address/capacity/hours/website | `settings` table, key `{orgId}:gym_info` | **No** — MySQL `settings` = 0 rows |
| `settings/app_preferences` | currency/date format/language | `settings` table, key `{orgId}:app_preferences` | **No** — 0 rows |
| `membership_plans` | Basic ₹999, Pro ₹2,499, Premium ₹7,999 | `membership_plans` table (org-scoped) | **No** — 0 rows |

## 3. MySQL state (read-only verification, TiDB `gympro`)

| Table | Rows |
|---|---:|
| users | 2 (0 platform_admin, 2 email_verified) |
| organization_memberships | 0 |
| organizations | 0 |
| branches / members / payments / attendance | 0 |
| membership_plans / settings / subscription_plans | 0 |
| flyway_schema_history | 11/11 applied, all success |

**Interpretation**: the DB is schema-complete but data-empty. The owner onboarding flow (platform-admin activation key → org + membership creation) has not been exercised against this DB, or data lives in a different environment. The 2 user rows cannot be mapped to Firestore `users` docs without printing PII — flagged as needing owner confirmation.

## 4. Authorization model verification

- **`users/{uid}.role` is NOT authoritative anywhere in the backend.** `OrgContextService` resolves roles exclusively from `organization_memberships` (+ `users.platform_admin` flag for platform admin). Firestore `users.role` survives only as a *rules-side fallback* in `callerRole()` — cosmetic, since no client reads Firestore data.
- Firebase Auth login, token verification, org/branch scoping: unchanged and intact.
- The Firestore `role: 'owner'` value does **not** grant anything in the app — org ownership requires a MySQL `organization_memberships` row with `role='org_owner'`, created via the activation-key onboarding flow.

## 5. Data availability through the API

| Feature | Source | Current state |
|---|---|---|
| Login / profile | `/api/me` → MySQL `users` | Works for the 2 existing users |
| Gym settings (`gym_info`) | `/api/settings/gym_info` → MySQL `settings` | Returns `{}` — Firestore values invisible |
| App preferences (currency) | `/api/settings/app_preferences` | Returns `{}` → INR default |
| Membership plans | `/api/membership-plans` → MySQL | Empty list — 3 Firestore plans not shown |
| Owner dashboard | org-scoped aggregates | No org exists yet → onboarding required |

## 6. Firestore rules compatibility

Denying client access to `settings`, `membership_plans`, `members`, etc. **cannot break**: login (Firebase Auth only), profile (`/api/me`), settings, plans, or preferences (all `/api/*` → MySQL). Admin SDK tasks unaffected. The only Firestore collections still client-accessible are `users` (self read/update own profile fields) and the org-structure collections (`organizations`, `organization_memberships`, `branches`) — none of which the frontend calls today.

## 7. Retention & rollback

- **Nothing was deleted or modified** — Firestore data untouched; rules not deployed.
- Recovery path if needed: Firebase Console → Firestore → export, or `gcloud firestore export` to Cloud Storage; data remains readable via Console/CLI regardless of rules (rules only restrict client SDK access).
- No verified backup/export of the Firestore data is known to exist — **recommend the owner export Firestore before any cleanup decision**.

## 8. Findings

| # | Severity | Finding | Status |
|---|---|---|---|
| F5-1 | **High** | Firestore `settings/gym_info`, `app_preferences`, and 3 `membership_plans` have no MySQL rows — app shows empty/default until recreated | Confirmed — needs data entry or migration |
| F5-2 | Medium | `users/{uid}.role` in Firestore is orphaned; MySQL has no role column by design — no action needed, but Firestore `owner` role must not be mistaken for app authority | Documented |
| F5-3 | Medium | MySQL `gympro` has 0 orgs/memberships — owner must complete activation-key onboarding for the app to be usable | Confirmed — by-design flow, not a defect |
| F5-4 | Info | 2 MySQL users vs unknown number of Firestore `users` docs — mapping unverified (PII not inspected) | Owner to confirm |
| F5-5 | Info | No Firestore backup/export verified | Recommend console export |

## 9. Recommendation

1. **Deploy the new rules** — safe: nothing the app uses is affected.
2. **Re-enter gym settings + recreate the 3 membership plans** via the admin UI (org-scoped, ~5 min) OR export Firestore docs and use `MIGRATION_IMPORT_DIR` JSON import for `membership_plans`/`settings`.
3. **Complete owner onboarding** (activation key → org creation) if not already done.
4. **Export Firestore** (console → export) as a backup before any future cleanup.
5. Do NOT delete Firestore collections yet — they are the only copy of that data.
