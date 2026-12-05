# Round 6 — Data Recovery, Owner Onboarding & Production Readiness

Date: 2026-12-04 · Commit: `84cc654` + uncommitted Round 5 fix · Auditor: Devin

## 1. Baseline verification

- Git: `main` @ `84cc654`, synced with origin. Uncommitted: 4 backend files (plan-delete 409 fix + test) + 5 audit docs — all preserved.
- Round 5 facts re-verified: backend suite re-run this round (see §8); frontend/rules suites unchanged since last green runs.

## 2. Phase A — Firestore backup status

- **No Firestore export exists.** `backups/` contains only a MySQL dump (`gympro_it-*.sql.gz`).
- **Safe export path (owner-run, read-only, ~2 min):**
  ```
  GOOGLE_APPLICATION_CREDENTIALS=<sa.json> FIREBASE_PROJECT_ID=gym-management-1d3a8 \
    node scripts/export-firestore.mjs firestore-export/
  ```
  `scripts/export-firestore.mjs` already exists — uses Admin SDK `listCollections()`, writes `<collection>.json` with Timestamps→ISO. Read-only; never modifies Firestore. Retain output outside the repo (contains PII — do NOT commit).
- Alternative: Firebase Console → Firestore → export to Cloud Storage (managed, restorable).
- **Awaiting owner authorization** — no export initiated.

## 3. Phase B — Owner onboarding verification: PASS

`OwnerRegistrationController` (`/api/owner`) reviewed line-by-line:

| Check | Result |
|---|---|
| Key validation | SHA-256 hash lookup only; raw key never stored |
| Revoked / redeemed / expired | 410 / 409 / 410 respectively |
| Atomic redemption | `redeem()` is a conditional UPDATE (0 rows → 409) — race-safe |
| Org + owner membership + branch + 14-day trial | single `@Transactional` — all-or-nothing |
| Slug uniqueness | 409 on conflict |
| Tier | hardcoded `free` — client cannot self-assign |
| Audit | `SystemLog` entry per registration |
| Duplicate onboarding | key single-use; membership id `uid:orgId` unique |

**First-owner steps:** platform admin creates activation key (`POST /api/platform/keys` or Admin UI) → owner signs up/in via Firebase → `POST /api/owner/validate-key` → `POST /api/owner/register` with org_name + branch_name → org, `org_owner` membership, branch, trial all provisioned atomically.

## 4. Phase C — Firestore→MySQL field mapping (ready, not executed)

| Firestore doc | MySQL target | Field mapping |
|---|---|---|
| `settings/gym_info` | `settings` key `{orgId}:gym_info` (JSON) | gymName→gym_name, address→address, capacity→capacity, openTime→open_time, closeTime→close_time, website→website |
| `settings/app_preferences` | `settings` key `{orgId}:app_preferences` | currency, dateFormat→date_format, language — verbatim JSON |
| `membership_plans` ×3 | `membership_plans` rows | name, price (₹999/2499/7999 → DECIMAL), duration ("1 month"/"3 months"/"1 year"), features (text), status=active; new UUIDs; `organization_id` = owner org |

**Restoration method A (recommended):** after onboarding, owner/admin enters via Settings + Membership Plans UI — ~5 min, zero risk.
**Method B:** `export-firestore.mjs` → reshape JSON → `MIGRATION_IMPORT_DIR` one-shot importer (allowlisted columns, transactional).
Missing-value rule: no fields invented; any absent required field → documented, owner confirms.

## 5. Phase D — First-owner acceptance plan (documented, requires live stack)

Login → owner dashboard → org info → branch CRUD → create 3 plans (Basic/Pro/Premium) → add member → record subscription → record payment → check-in attendance → edit gym_info + app_preferences → verify currency symbol renders. Negative: member-role token → 403 on owner endpoints; other-org `X-Org-Id` → 403/404. Uses synthetic data only.

## 6. Phase E — Defects

None new found this round — onboarding flow, plan-delete fix (409), and authz all verified. No migrations needed.

## 7. Phase F — Firestore rules

Local rules unchanged since Round 2 (149/149 emulator tests). Live production rules still **unknown** — owner must check Firebase Console → Firestore → Rules. Deploy command when approved: `firebase deploy --only firestore:rules --project gym-management-1d3a8`.

## 8. Phase G — Playwright provisioning (documented)

Requires: test Firebase project (NOT production `gym-management-1d3a8`), 7 accounts with shared `E2E_PASSWORD`, `gympro_it` DB, backend on :8091. Env vars: `E2E_{OWNER,PLATFORM,MEMBER,STAFF,TRAINER,ORGADMIN,BRANCHMANAGER}_EMAIL`, `E2E_PASSWORD`, `E2E_API_BASE_URL`, `E2E_DB_NAME=gympro_it`, `E2E_PORT=5174`. **Awaiting approval** — no accounts created.

## 9. Phase H — Test results (this round)

| Suite | Result |
|---|---|
| Backend `mvn clean test` | **182/182** (incl. plan-delete 409 regression) |
| Vitest | 113/113 (unchanged) |
| Firestore rules emulator | 149/149 (unchanged) |
| ESLint / build / diff-check | 0 errors / PASS / clean (unchanged) |
| Playwright unauthenticated | 7/7 (unchanged); authenticated blocked |

## 10. Remaining owner actions

1. Run `export-firestore.mjs` (or console export) → retain backup outside repo
2. Check live Firestore rules in console; deploy local rules if stale
3. Create platform-admin activation key → onboard first owner
4. Re-enter gym settings + 3 plans via UI (or JSON import)
5. (Optional) provision E2E accounts on a test Firebase project

## 11. Release recommendation

**B — conditionally ready.** Code is verified; release is gated on owner actions: Firestore backup, rules deploy decision, and first-owner onboarding. No code blockers remain.
