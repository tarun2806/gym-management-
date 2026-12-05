# Round 13 — Phase 1: Repository Inventory & Source Coverage Tracker

Date: 2026-12-05 · Branch `main` @ `3ec308e` · This is the central tracker for subsequent audit phases. **No file listed below has been line-inspected in this phase — all statuses are "Not inspected" unless prior-round evidence is cited.**

## 1. Git baseline

- Branch `main`; HEAD `3ec308e` (security: harden Firestore rules).
- Modified: `README.md` (Round 12 doc fixes). Untracked: `docs/audit/ROUND_9–12` reports (6 files).
- No staged changes, no deletions, `git diff --check` clean.

## 2. Source file counts (tracked, first-party)

| Area | Files | Notes |
|---|---|---|
| `backend/src/main/java` | 99 | controllers, services, security, models, repositories, config, migration runner |
| `backend/src/test/java` | 19 | JUnit suites (182 tests total) |
| `backend/src/main/resources` | migrations V1–V11 + `application.yml` | Flyway |
| `frontend/src` | 73 | 52 jsx + libs + 6 test files (113 Vitest) |
| `frontend/e2e` | 9 spec files + helpers | Playwright, 29 tests (authenticated specs skip without creds) |
| `frontend/firestore-tests` | 1 | rules test suite (165 tests) |
| Config/infra | ~20 | vite/vitest/playwright/tailwind/eslint configs, vercel.json, firebase.json, netlify.toml (stale), .firebaserc, package manifests, Dockerfile, ci.yml |
| `scripts/` | 6 | migration/backup utilities |
| `docs/` | 73 md | audit evidence + guides (excluded from source inspection) |
| **Total tracked source (excl. docs)** | **249** | plus docs |

## 3. Exclusions (recorded, not inspected line-by-line)

- `node_modules/`, `frontend/dist/`, `backend/target/`, `.vite/` — generated/vendored.
- `package-lock.json`, `backend` Maven deps — supply-chain surface reviewed via `npm audit` in CI, not line-read.
- `backups/*.sql.gz` — binary DB dump (gitignored).
- `firestore-debug.log`, `.DS_Store` — gitignored runtime artifacts.
- Images/fonts in `frontend/public`.

## 4. Security-sensitive files (priority for Phase 2+)

- `backend/.../security/` (SecurityConfig, FirebaseAuthProvider, filters) — token verification, fail-closed.
- `backend/.../auth/OrgContextService.java` — sole role/tenant authority.
- `backend/.../owner/OwnerRegistrationController.java`, `admin/PlatformAdminController.java`, activation-key entities/repos — onboarding + key crypto (SHA-256, single-use redeem).
- `backend/.../admin/AdminController.java` — DTO safety (no passwordHash).
- `firestore.rules` — deployed, byte-verified vs prod (Round 8).
- `frontend/src/lib/firebase.js`, `AuthContext.jsx`, `api.js`, `permissions.js` — client auth surface.
- `backend/.env.example`, `frontend/.env.example` — contract only (no secrets).
- `.github/workflows/ci.yml`, `backend/Dockerfile`, `frontend/vercel.json` — supply chain.

## 5. Structural findings (Phase 1 scan)

| Finding | Severity | Detail |
|---|---|---|
| Duplicate basenames | ℹ️ Benign | `Organizations.jsx` ×2 = different features (tenant vs platform admin); `index.js` ×2 = barrel exports; `.env.example` ×2 = per-package templates; `SECURITY_AUDIT_REPORT.md` ×2 (docs/qa vs docs/security — possible content overlap, verify Phase doc review) |
| `netlify.toml` | P4 | Obsolete — duplicates `vercel.json`; Netlify not a deploy target. Harmless; removal optional |
| `DietPlans.jsx` hardcoded `org_id:"default-org"` | P3 | Dead field — backend ignores body org_id, uses validated `X-Org-Id` header (verified Round 12) |
| Unused `db` export in `firebase.js` | P4 | Firestore client instantiated but no app code uses it; rules deny all business collections anyway |
| No Python | ✅ | Zero `.py` files tracked |
| Broken imports/orphans | — | None detected in Phase 1 static scan; ESLint 0 errors, build PASS corroborate |

## 6. Inspection plan (subsequent phases)

1. **Phase 2 — security core**: SecurityConfig, FirebaseAuthProvider, OrgContextService, OwnerRegistration/PlatformAdmin, AdminController, all *Repository query scoping.
2. **Phase 3 — controllers/services**: 25 controllers line-inspection for authz/validation/DTO leakage (batch by domain).
3. **Phase 4 — entities/migrations**: 32 entities vs V1–V11 schema agreement.
4. **Phase 5 — frontend**: App.jsx routes (done R12), api.js, AuthContext, OrganizationContext, permissions.js, then page-level sweep of 30+ pages for dead actions/unhandled errors.
5. **Phase 6 — tests/config**: e2e helpers, vitest configs, ci.yml, Dockerfile, vercel.json.
6. Each file's row below gets updated to Inspected/Verified/Findings as phases complete.

## 7. Complete file inventory (249 files)

Legend: Security = HIGH/MED/LOW sensitivity. Status column is the live tracker — update as phases progress.

| # | Path | Type | Layer | Lines | Purpose | Imports/deps | Callers/consumers | Security | Feature | Status | Tests | Findings |
|---|---|---|---|---|---|---|---|---|---|---|---|---|
| 1 | `.firebaserc` | firebaserc | infra-config | 5 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 2 | `.github/workflows/ci.yml` | yml | ci | 73 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 3 | `.gitignore` | gitignore | other | 58 | TBD-phase2 | TBD | TBD | LOW | TBD | Not inspected | TBD | — |
| 4 | `README.md` | md | other | 125 | TBD-phase2 | TBD | TBD | LOW | TBD | Not inspected | TBD | — |
| 5 | `backend/.env.example` | example | config-template | 38 | TBD-phase2 | TBD | TBD | LOW | TBD | Not inspected | TBD | — |
| 6 | `backend/Dockerfile` |  | build | 33 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 7 | `backend/docker-compose.yml` | yml | other | 22 | TBD-phase2 | TBD | TBD | LOW | TBD | Not inspected | TBD | — |
| 8 | `backend/pom.xml` | xml | build | 139 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 9 | `backend/src/main/java/com/gympro/api/GymProApplication.java` | java | other | 15 | TBD-phase2 | TBD | TBD | LOW | TBD | Not inspected | TBD | — |
| 10 | `backend/src/main/java/com/gympro/api/admin/AdminController.java` | java | api | 416 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 11 | `backend/src/main/java/com/gympro/api/attendance/AttendanceController.java` | java | api | 119 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 12 | `backend/src/main/java/com/gympro/api/auth/MeController.java` | java | auth | 249 | TBD-phase2 | TBD | TBD | HIGH | TBD | Not inspected | TBD | — |
| 13 | `backend/src/main/java/com/gympro/api/auth/OrgContextService.java` | java | auth | 254 | TBD-phase2 | TBD | TBD | HIGH | TBD | Not inspected | TBD | — |
| 14 | `backend/src/main/java/com/gympro/api/billing/InvoiceController.java` | java | api | 135 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 15 | `backend/src/main/java/com/gympro/api/classes/ClassController.java` | java | api | 211 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 16 | `backend/src/main/java/com/gympro/api/config/ProductionConfigValidator.java` | java | service | 98 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 17 | `backend/src/main/java/com/gympro/api/dashboard/DashboardController.java` | java | api | 118 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 18 | `backend/src/main/java/com/gympro/api/equipment/EquipmentController.java` | java | api | 126 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 19 | `backend/src/main/java/com/gympro/api/expenses/ExpenseController.java` | java | api | 114 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 20 | `backend/src/main/java/com/gympro/api/inventory/InventoryController.java` | java | api | 162 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 21 | `backend/src/main/java/com/gympro/api/jobs/MembershipExpiryScheduler.java` | java | other | 68 | TBD-phase2 | TBD | TBD | LOW | TBD | Not inspected | TBD | — |
| 22 | `backend/src/main/java/com/gympro/api/mail/EmailService.java` | java | service | 96 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 23 | `backend/src/main/java/com/gympro/api/memberinvite/MemberInvitationController.java` | java | onboarding | 336 | TBD-phase2 | TBD | TBD | HIGH | TBD | Not inspected | TBD | — |
| 24 | `backend/src/main/java/com/gympro/api/memberinvite/MemberSelfController.java` | java | api | 284 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 25 | `backend/src/main/java/com/gympro/api/members/MemberController.java` | java | api | 266 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 26 | `backend/src/main/java/com/gympro/api/migration/MigrationImportRunner.java` | java | service | 205 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 27 | `backend/src/main/java/com/gympro/api/model/Attendance.java` | java | persistence | 43 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 28 | `backend/src/main/java/com/gympro/api/model/Branch.java` | java | persistence | 38 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 29 | `backend/src/main/java/com/gympro/api/model/ClassBooking.java` | java | persistence | 37 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 30 | `backend/src/main/java/com/gympro/api/model/DietPlan.java` | java | persistence | 40 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 31 | `backend/src/main/java/com/gympro/api/model/Equipment.java` | java | persistence | 60 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 32 | `backend/src/main/java/com/gympro/api/model/Expense.java` | java | persistence | 51 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 33 | `backend/src/main/java/com/gympro/api/model/GymClass.java` | java | persistence | 49 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 34 | `backend/src/main/java/com/gympro/api/model/Invoice.java` | java | persistence | 55 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 35 | `backend/src/main/java/com/gympro/api/model/Member.java` | java | persistence | 65 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 36 | `backend/src/main/java/com/gympro/api/model/MemberInvitation.java` | java | onboarding | 37 | TBD-phase2 | TBD | TBD | HIGH | TBD | Not inspected | TBD | — |
| 37 | `backend/src/main/java/com/gympro/api/model/MemberSubscription.java` | java | persistence | 63 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 38 | `backend/src/main/java/com/gympro/api/model/MembershipPlan.java` | java | persistence | 45 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 39 | `backend/src/main/java/com/gympro/api/model/Notification.java` | java | persistence | 34 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 40 | `backend/src/main/java/com/gympro/api/model/Organization.java` | java | persistence | 48 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 41 | `backend/src/main/java/com/gympro/api/model/OrganizationMembership.java` | java | persistence | 51 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 42 | `backend/src/main/java/com/gympro/api/model/OrganizationSubscription.java` | java | persistence | 26 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 43 | `backend/src/main/java/com/gympro/api/model/OwnerActivationKey.java` | java | onboarding | 28 | TBD-phase2 | TBD | TBD | HIGH | TBD | Not inspected | TBD | — |
| 44 | `backend/src/main/java/com/gympro/api/model/Payment.java` | java | persistence | 72 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 45 | `backend/src/main/java/com/gympro/api/model/PayrollEntry.java` | java | persistence | 65 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 46 | `backend/src/main/java/com/gympro/api/model/Product.java` | java | persistence | 46 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 47 | `backend/src/main/java/com/gympro/api/model/PtPackage.java` | java | persistence | 42 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 48 | `backend/src/main/java/com/gympro/api/model/PtSession.java` | java | persistence | 48 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 49 | `backend/src/main/java/com/gympro/api/model/Setting.java` | java | persistence | 18 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 50 | `backend/src/main/java/com/gympro/api/model/StockMovement.java` | java | persistence | 50 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 51 | `backend/src/main/java/com/gympro/api/model/SubscriptionEvent.java` | java | persistence | 19 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 52 | `backend/src/main/java/com/gympro/api/model/SubscriptionPayment.java` | java | persistence | 26 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 53 | `backend/src/main/java/com/gympro/api/model/SubscriptionPlan.java` | java | persistence | 25 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 54 | `backend/src/main/java/com/gympro/api/model/SystemLog.java` | java | persistence | 41 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 55 | `backend/src/main/java/com/gympro/api/model/Trainer.java` | java | persistence | 43 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 56 | `backend/src/main/java/com/gympro/api/model/User.java` | java | persistence | 67 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 57 | `backend/src/main/java/com/gympro/api/model/WorkoutPlan.java` | java | persistence | 44 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 58 | `backend/src/main/java/com/gympro/api/notifications/NotificationController.java` | java | api | 54 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 59 | `backend/src/main/java/com/gympro/api/org/OrgController.java` | java | api | 294 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 60 | `backend/src/main/java/com/gympro/api/owner/OwnerRegistrationController.java` | java | onboarding | 174 | TBD-phase2 | TBD | TBD | HIGH | TBD | Not inspected | TBD | — |
| 61 | `backend/src/main/java/com/gympro/api/payments/PaymentController.java` | java | api | 215 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 62 | `backend/src/main/java/com/gympro/api/payments/PaymentGatewayController.java` | java | api | 251 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 63 | `backend/src/main/java/com/gympro/api/payroll/PayrollController.java` | java | api | 129 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 64 | `backend/src/main/java/com/gympro/api/plans/MembershipPlanController.java` | java | api | 120 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 65 | `backend/src/main/java/com/gympro/api/platform/PlatformAdminController.java` | java | onboarding | 381 | TBD-phase2 | TBD | TBD | HIGH | TBD | Not inspected | TBD | — |
| 66 | `backend/src/main/java/com/gympro/api/pt/PtController.java` | java | api | 176 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 67 | `backend/src/main/java/com/gympro/api/repository/AttendanceRepository.java` | java | persistence | 33 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 68 | `backend/src/main/java/com/gympro/api/repository/BranchRepository.java` | java | persistence | 11 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 69 | `backend/src/main/java/com/gympro/api/repository/ClassBookingRepository.java` | java | persistence | 17 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 70 | `backend/src/main/java/com/gympro/api/repository/DietPlanRepository.java` | java | persistence | 12 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 71 | `backend/src/main/java/com/gympro/api/repository/EquipmentRepository.java` | java | persistence | 12 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 72 | `backend/src/main/java/com/gympro/api/repository/ExpenseRepository.java` | java | persistence | 16 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 73 | `backend/src/main/java/com/gympro/api/repository/GymClassRepository.java` | java | persistence | 32 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 74 | `backend/src/main/java/com/gympro/api/repository/InvoiceRepository.java` | java | persistence | 16 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 75 | `backend/src/main/java/com/gympro/api/repository/MemberInvitationRepository.java` | java | onboarding | 20 | TBD-phase2 | TBD | TBD | HIGH | TBD | Not inspected | TBD | — |
| 76 | `backend/src/main/java/com/gympro/api/repository/MemberRepository.java` | java | persistence | 49 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 77 | `backend/src/main/java/com/gympro/api/repository/MemberSubscriptionRepository.java` | java | persistence | 18 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 78 | `backend/src/main/java/com/gympro/api/repository/MembershipPlanRepository.java` | java | persistence | 11 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 79 | `backend/src/main/java/com/gympro/api/repository/NotificationRepository.java` | java | persistence | 11 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 80 | `backend/src/main/java/com/gympro/api/repository/OrganizationMembershipRepository.java` | java | persistence | 18 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 81 | `backend/src/main/java/com/gympro/api/repository/OrganizationRepository.java` | java | persistence | 27 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 82 | `backend/src/main/java/com/gympro/api/repository/OrganizationSubscriptionRepository.java` | java | persistence | 22 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 83 | `backend/src/main/java/com/gympro/api/repository/OwnerActivationKeyRepository.java` | java | onboarding | 21 | TBD-phase2 | TBD | TBD | HIGH | TBD | Not inspected | TBD | — |
| 84 | `backend/src/main/java/com/gympro/api/repository/PaymentRepository.java` | java | persistence | 32 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 85 | `backend/src/main/java/com/gympro/api/repository/PayrollEntryRepository.java` | java | persistence | 16 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 86 | `backend/src/main/java/com/gympro/api/repository/ProductRepository.java` | java | persistence | 12 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 87 | `backend/src/main/java/com/gympro/api/repository/PtPackageRepository.java` | java | persistence | 12 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 88 | `backend/src/main/java/com/gympro/api/repository/PtSessionRepository.java` | java | persistence | 15 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 89 | `backend/src/main/java/com/gympro/api/repository/SettingRepository.java` | java | persistence | 9 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 90 | `backend/src/main/java/com/gympro/api/repository/StockMovementRepository.java` | java | persistence | 14 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 91 | `backend/src/main/java/com/gympro/api/repository/SubscriptionEventRepository.java` | java | persistence | 9 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 92 | `backend/src/main/java/com/gympro/api/repository/SubscriptionPaymentRepository.java` | java | persistence | 14 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 93 | `backend/src/main/java/com/gympro/api/repository/SubscriptionPlanRepository.java` | java | persistence | 12 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 94 | `backend/src/main/java/com/gympro/api/repository/SystemLogRepository.java` | java | persistence | 13 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 95 | `backend/src/main/java/com/gympro/api/repository/TrainerRepository.java` | java | persistence | 12 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 96 | `backend/src/main/java/com/gympro/api/repository/UserRepository.java` | java | persistence | 9 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 97 | `backend/src/main/java/com/gympro/api/repository/WorkoutPlanRepository.java` | java | persistence | 12 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 98 | `backend/src/main/java/com/gympro/api/security/AppUserPrincipal.java` | java | security | 20 | TBD-phase2 | TBD | TBD | HIGH | TBD | Not inspected | TBD | — |
| 99 | `backend/src/main/java/com/gympro/api/security/FirebaseAuthProvider.java` | java | security | 162 | TBD-phase2 | TBD | TBD | HIGH | TBD | Not inspected | TBD | — |
| 100 | `backend/src/main/java/com/gympro/api/security/FirebaseTokenFilter.java` | java | security | 119 | TBD-phase2 | TBD | TBD | HIGH | TBD | Not inspected | TBD | — |
| 101 | `backend/src/main/java/com/gympro/api/security/RateLimitFilter.java` | java | security | 96 | TBD-phase2 | TBD | TBD | HIGH | TBD | Not inspected | TBD | — |
| 102 | `backend/src/main/java/com/gympro/api/security/SecurityConfig.java` | java | security | 114 | TBD-phase2 | TBD | TBD | HIGH | TBD | Not inspected | TBD | — |
| 103 | `backend/src/main/java/com/gympro/api/settings/SettingsController.java` | java | api | 62 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 104 | `backend/src/main/java/com/gympro/api/subscription/SubscriptionController.java` | java | api | 227 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 105 | `backend/src/main/java/com/gympro/api/subscription/SubscriptionService.java` | java | service | 216 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 106 | `backend/src/main/java/com/gympro/api/trainers/TrainerController.java` | java | api | 128 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 107 | `backend/src/main/java/com/gympro/api/training/PlanController.java` | java | api | 181 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 108 | `backend/src/main/resources/application.yml` | yml | config | 58 | TBD-phase2 | TBD | TBD | LOW | TBD | Not inspected | TBD | — |
| 109 | `backend/src/main/resources/db/migration/V10__payments_plans_hardening.sql` | sql | migration | 11 | TBD-phase2 | TBD | TBD | HIGH | TBD | Not inspected | TBD | — |
| 110 | `backend/src/main/resources/db/migration/V11__phase6_reliability.sql` | sql | migration | 46 | TBD-phase2 | TBD | TBD | HIGH | TBD | Not inspected | TBD | — |
| 111 | `backend/src/main/resources/db/migration/V1__init.sql` | sql | migration | 442 | TBD-phase2 | TBD | TBD | HIGH | TBD | Not inspected | TBD | — |
| 112 | `backend/src/main/resources/db/migration/V2__class_bookings_booked_date.sql` | sql | migration | 6 | TBD-phase2 | TBD | TBD | HIGH | TBD | Not inspected | TBD | — |
| 113 | `backend/src/main/resources/db/migration/V3__user_notification_state.sql` | sql | migration | 4 | TBD-phase2 | TBD | TBD | HIGH | TBD | Not inspected | TBD | — |
| 114 | `backend/src/main/resources/db/migration/V4__user_preferences.sql` | sql | migration | 4 | TBD-phase2 | TBD | TBD | HIGH | TBD | Not inspected | TBD | — |
| 115 | `backend/src/main/resources/db/migration/V5__owner_activation_keys.sql` | sql | migration | 14 | TBD-phase2 | TBD | TBD | HIGH | TBD | Not inspected | TBD | — |
| 116 | `backend/src/main/resources/db/migration/V6__member_invitations.sql` | sql | migration | 17 | TBD-phase2 | TBD | TBD | HIGH | TBD | Not inspected | TBD | — |
| 117 | `backend/src/main/resources/db/migration/V7__subscriptions.sql` | sql | migration | 70 | TBD-phase2 | TBD | TBD | HIGH | TBD | Not inspected | TBD | — |
| 118 | `backend/src/main/resources/db/migration/V8__tenant_lookup_indexes.sql` | sql | migration | 7 | TBD-phase2 | TBD | TBD | HIGH | TBD | Not inspected | TBD | — |
| 119 | `backend/src/main/resources/db/migration/V9__org_invitations.sql` | sql | migration | 7 | TBD-phase2 | TBD | TBD | HIGH | TBD | Not inspected | TBD | — |
| 120 | `backend/src/test/java/com/gympro/api/AdminRoleEscalationTest.java` | java | test | 316 | TBD-phase2 | TBD | TBD | LOW | TBD | Not inspected | TBD | — |
| 121 | `backend/src/test/java/com/gympro/api/ControllerBranchIsolationTest.java` | java | test | 352 | TBD-phase2 | TBD | TBD | LOW | TBD | Not inspected | TBD | — |
| 122 | `backend/src/test/java/com/gympro/api/EmailVerificationSyncTest.java` | java | test | 89 | TBD-phase2 | TBD | TBD | LOW | TBD | Not inspected | TBD | — |
| 123 | `backend/src/test/java/com/gympro/api/MemberControllerAuthzTest.java` | java | test | 110 | TBD-phase2 | TBD | TBD | LOW | TBD | Not inspected | TBD | — |
| 124 | `backend/src/test/java/com/gympro/api/MemberInvitationTest.java` | java | onboarding | 285 | TBD-phase2 | TBD | TBD | HIGH | TBD | Not inspected | TBD | — |
| 125 | `backend/src/test/java/com/gympro/api/MemberSelfControllerTest.java` | java | test | 263 | TBD-phase2 | TBD | TBD | LOW | TBD | Not inspected | TBD | — |
| 126 | `backend/src/test/java/com/gympro/api/OrgContextServiceTest.java` | java | auth | 151 | TBD-phase2 | TBD | TBD | HIGH | TBD | Not inspected | TBD | — |
| 127 | `backend/src/test/java/com/gympro/api/OrgLeaveTest.java` | java | test | 97 | TBD-phase2 | TBD | TBD | LOW | TBD | Not inspected | TBD | — |
| 128 | `backend/src/test/java/com/gympro/api/OwnerRegistrationTest.java` | java | test | 136 | TBD-phase2 | TBD | TBD | LOW | TBD | Not inspected | TBD | — |
| 129 | `backend/src/test/java/com/gympro/api/OperationsTest.java` | java | test | 212 | TBD-phase2 | TBD | TBD | LOW | TBD | Not inspected | TBD | — |
| 130 | `backend/src/test/java/com/gympro/api/ReliabilityTest.java` | java | test | 179 | TBD-phase2 | TBD | TBD | LOW | TBD | Not inspected | TBD | — |
| 131 | `backend/src/test/java/com/gympro/api/PlatformAdminAccessTest.java` | java | onboarding | 143 | TBD-phase2 | TBD | TBD | HIGH | TBD | Not inspected | TBD | — |
| 132 | `backend/src/test/java/com/gympro/api/PublicApiSecurityTest.java` | java | test | 72 | TBD-phase2 | TBD | TBD | LOW | TBD | Not inspected | TBD | — |
| 133 | `backend/src/test/java/com/gympro/api/RepositoryIsolationTest.java` | java | persistence | 109 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 134 | `backend/src/test/java/com/gympro/api/SubscriptionEnforcementTest.java` | java | test | 98 | TBD-phase2 | TBD | TBD | LOW | TBD | Not inspected | TBD | — |
| 135 | `backend/src/test/java/com/gympro/api/SubscriptionServiceTest.java` | java | test | 145 | TBD-phase2 | TBD | TBD | LOW | TBD | Not inspected | TBD | — |
| 136 | `backend/src/test/java/com/gympro/api/config/ProductionConfigValidatorTest.java` | java | test | 164 | TBD-phase2 | TBD | TBD | LOW | TBD | Not inspected | TBD | — |
| 137 | `backend/src/test/java/com/gympro/api/jobs/MembershipExpirySchedulerTest.java` | java | test | 137 | TBD-phase2 | TBD | TBD | LOW | TBD | Not inspected | TBD | — |
| 138 | `backend/src/test/java/com/gympro/api/security/FirebaseAuthProviderTest.java` | java | test | 196 | TBD-phase2 | TBD | TBD | LOW | TBD | Not inspected | TBD | — |
| 139 | `firebase.json` | json | infra-config | 27 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 140 | `firestore.indexes.json` | json | infra-config | 102 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 141 | `firestore.rules` | rules | security-rules | 191 | TBD-phase2 | TBD | TBD | HIGH | TBD | Not inspected | TBD | — |
| 142 | `frontend/.env.example` | example | config-template | 17 | TBD-phase2 | TBD | TBD | LOW | TBD | Not inspected | TBD | — |
| 143 | `frontend/.npmrc` | npmrc | build | 1 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 144 | `frontend/e2e/auth-security.spec.js` | js | e2e | 29 | TBD-phase2 | TBD | TBD | LOW | TBD | Not inspected | TBD | — |
| 145 | `frontend/e2e/auth.spec.js` | js | e2e | 53 | TBD-phase2 | TBD | TBD | LOW | TBD | Not inspected | TBD | — |
| 146 | `frontend/e2e/crud.spec.js` | js | e2e | 29 | TBD-phase2 | TBD | TBD | LOW | TBD | Not inspected | TBD | — |
| 147 | `frontend/e2e/helpers.js` | js | e2e | 113 | TBD-phase2 | TBD | TBD | LOW | TBD | Not inspected | TBD | — |
| 148 | `frontend/e2e/journeys.spec.js` | js | e2e | 51 | TBD-phase2 | TBD | TBD | LOW | TBD | Not inspected | TBD | — |
| 149 | `frontend/e2e/mobile.spec.js` | js | e2e | 20 | TBD-phase2 | TBD | TBD | LOW | TBD | Not inspected | TBD | — |
| 150 | `frontend/e2e/roles-admin-bm.spec.js` | js | e2e | 123 | TBD-phase2 | TBD | TBD | LOW | TBD | Not inspected | TBD | — |
| 151 | `frontend/e2e/routes.spec.js` | js | e2e | 72 | TBD-phase2 | TBD | TBD | LOW | TBD | Not inspected | TBD | — |
| 152 | `frontend/e2e/screenshots.spec.js` | js | e2e | 33 | TBD-phase2 | TBD | TBD | LOW | TBD | Not inspected | TBD | — |
| 153 | `frontend/e2e/shell.spec.js` | js | e2e | 28 | TBD-phase2 | TBD | TBD | LOW | TBD | Not inspected | TBD | — |
| 154 | `frontend/e2e/viewports.spec.js` | js | e2e | 18 | TBD-phase2 | TBD | TBD | LOW | TBD | Not inspected | TBD | — |
| 155 | `frontend/eslint.config.js` | js | build | 54 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 156 | `frontend/firestore-tests/rules.test.js` | js | rules-test | 398 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 157 | `frontend/index.html` | html | build | 26 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 158 | `frontend/package-lock.json` | json | build | 15846 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 159 | `frontend/package.json` | json | build | 52 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 160 | `frontend/playwright.config.js` | js | build | 24 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 161 | `frontend/postcss.config.js` | js | build | 6 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 162 | `frontend/public/robots.txt` | txt | other | 19 | TBD-phase2 | TBD | TBD | LOW | TBD | Not inspected | TBD | — |
| 163 | `frontend/public/sitemap.xml` | xml | other | 10 | TBD-phase2 | TBD | TBD | LOW | TBD | Not inspected | TBD | — |
| 164 | `frontend/src/App.jsx` | jsx | other | 257 | TBD-phase2 | TBD | TBD | LOW | TBD | Inspected (Ph3 scan) | TBD | — |
| 165 | `frontend/src/components/layout/ErrorBoundary.jsx` | jsx | ui | 33 | TBD-phase2 | TBD | TBD | LOW | TBD | Inspected (Ph3 scan) | TBD | — |
| 166 | `frontend/src/components/layout/Header.jsx` | jsx | ui | 234 | TBD-phase2 | TBD | TBD | LOW | TBD | Inspected (Ph3 scan) | TBD | — |
| 167 | `frontend/src/components/layout/Layout.jsx` | jsx | ui | 42 | TBD-phase2 | TBD | TBD | LOW | TBD | Inspected (Ph3 scan) | TBD | — |
| 168 | `frontend/src/components/layout/ProtectedRoute.jsx` | jsx | ui | 27 | TBD-phase2 | TBD | TBD | LOW | TBD | Inspected (Ph3 scan) | TBD | — |
| 169 | `frontend/src/components/layout/Sidebar.jsx` | jsx | ui | 176 | TBD-phase2 | TBD | TBD | LOW | TBD | Inspected (Ph3 scan) | TBD | — |
| 170 | `frontend/src/components/ui/Button.jsx` | jsx | ui | 63 | TBD-phase2 | TBD | TBD | LOW | TBD | Inspected (Ph3 scan) | TBD | — |
| 171 | `frontend/src/components/ui/Card.jsx` | jsx | ui | 36 | TBD-phase2 | TBD | TBD | LOW | TBD | Inspected (Ph3 scan) | TBD | — |
| 172 | `frontend/src/components/ui/Form.jsx` | jsx | ui | 76 | TBD-phase2 | TBD | TBD | LOW | TBD | Inspected (Ph3 scan) | TBD | — |
| 173 | `frontend/src/components/ui/Modal.jsx` | jsx | ui | 81 | TBD-phase2 | TBD | TBD | LOW | TBD | Inspected (Ph3 scan) | TBD | — |
| 174 | `frontend/src/components/ui/SearchInput.jsx` | jsx | ui | 42 | TBD-phase2 | TBD | TBD | LOW | TBD | Inspected (Ph3 scan) | TBD | — |
| 175 | `frontend/src/components/ui/Toast.jsx` | jsx | ui | 50 | TBD-phase2 | TBD | TBD | LOW | TBD | Inspected (Ph3 scan) | TBD | — |
| 176 | `frontend/src/components/ui/index.js` | js | ui | 8 | TBD-phase2 | TBD | TBD | LOW | TBD | Inspected (Ph3 scan) | TBD | — |
| 177 | `frontend/src/contexts/AuthContext.jsx` | jsx | core | 322 | TBD-phase2 | TBD | TBD | HIGH | TBD | Inspected (Ph3 scan) | TBD | — |
| 178 | `frontend/src/contexts/OrganizationContext.jsx` | jsx | core | 227 | TBD-phase2 | TBD | TBD | HIGH | TBD | Inspected (Ph3 scan) | TBD | — |
| 179 | `frontend/src/index.css` | css | other | 79 | TBD-phase2 | TBD | TBD | LOW | TBD | Inspected (Ph3 scan) | TBD | — |
| 180 | `frontend/src/lib/__tests__/currency.test.js` | js | lib | 63 | TBD-phase2 | TBD | TBD | LOW | TBD | Inspected (Ph3 scan) | TBD | — |
| 181 | `frontend/src/lib/__tests__/notifications.test.js` | js | lib | 172 | TBD-phase2 | TBD | TBD | LOW | TBD | Inspected (Ph3 scan) | TBD | — |
| 182 | `frontend/src/lib/__tests__/permissions.test.js` | js | lib | 198 | TBD-phase2 | TBD | TBD | LOW | TBD | Inspected (Ph3 scan) | TBD | — |
| 183 | `frontend/src/lib/__tests__/plans.test.js` | js | lib | 130 | TBD-phase2 | TBD | TBD | LOW | TBD | Inspected (Ph3 scan) | TBD | — |
| 184 | `frontend/src/lib/__tests__/workouts.test.js` | js | lib | 155 | TBD-phase2 | TBD | TBD | LOW | TBD | Inspected (Ph3 scan) | TBD | — |
| 185 | `frontend/src/lib/api.js` | js | core | 59 | TBD-phase2 | TBD | TBD | HIGH | TBD | Inspected (Ph3 scan) | TBD | — |
| 186 | `frontend/src/lib/audit.js` | js | lib | 14 | TBD-phase2 | TBD | TBD | LOW | TBD | Inspected (Ph3 scan) | TBD | — |
| 187 | `frontend/src/lib/cache.js` | js | lib | 34 | TBD-phase2 | TBD | TBD | LOW | TBD | Inspected (Ph3 scan) | TBD | — |
| 188 | `frontend/src/lib/currency.js` | js | lib | 36 | TBD-phase2 | TBD | TBD | LOW | TBD | Inspected (Ph3 scan) | TBD | — |
| 189 | `frontend/src/lib/firebase.js` | js | core | 47 | TBD-phase2 | TBD | TBD | HIGH | TBD | Inspected (Ph3 scan) | TBD | — |
| 190 | `frontend/src/lib/notifications.js` | js | lib | 95 | TBD-phase2 | TBD | TBD | LOW | TBD | Inspected (Ph3 scan) | TBD | — |
| 191 | `frontend/src/lib/permissions.js` | js | core | 178 | TBD-phase2 | TBD | TBD | HIGH | TBD | Inspected (Ph3 scan) | TBD | — |
| 192 | `frontend/src/lib/plans.js` | js | lib | 59 | TBD-phase2 | TBD | TBD | LOW | TBD | Inspected (Ph3 scan) | TBD | — |
| 193 | `frontend/src/lib/services/index.js` | js | lib | 234 | TBD-phase2 | TBD | TBD | LOW | TBD | Inspected (Ph3 scan) | TBD | — |
| 194 | `frontend/src/lib/workouts.js` | js | lib | 40 | TBD-phase2 | TBD | TBD | LOW | TBD | Inspected (Ph3 scan) | TBD | — |
| 195 | `frontend/src/main.jsx` | jsx | other | 9 | TBD-phase2 | TBD | TBD | LOW | TBD | Inspected (Ph3 scan) | TBD | — |
| 196 | `frontend/src/pages/admin/Admin.jsx` | jsx | ui | 990 | TBD-phase2 | TBD | TBD | LOW | TBD | Inspected (Ph3 scan) | TBD | — |
| 197 | `frontend/src/pages/attendance/Attendance.jsx` | jsx | ui | 298 | TBD-phase2 | TBD | TBD | LOW | TBD | Inspected (Ph3 scan) | TBD | — |
| 198 | `frontend/src/pages/auth/Login.jsx` | jsx | auth-ui | 570 | TBD-phase2 | TBD | TBD | HIGH | TBD | Inspected (Ph3 scan) | TBD | — |
| 199 | `frontend/src/pages/classes/Classes.jsx` | jsx | ui | 389 | TBD-phase2 | TBD | TBD | LOW | TBD | Inspected (Ph3 scan) | TBD | — |
| 200 | `frontend/src/pages/dashboard/Dashboard.jsx` | jsx | ui | 296 | TBD-phase2 | TBD | TBD | LOW | TBD | Inspected (Ph3 scan) | TBD | — |
| 201 | `frontend/src/pages/inventory/Equipment.jsx` | jsx | ui | 435 | TBD-phase2 | TBD | TBD | LOW | TBD | Inspected (Ph3 scan) | TBD | — |
| 202 | `frontend/src/pages/inventory/Inventory.jsx` | jsx | ui | 258 | TBD-phase2 | TBD | TBD | LOW | TBD | Inspected (Ph3 scan) | TBD | — |
| 203 | `frontend/src/pages/marketing/About.jsx` | jsx | ui | 39 | TBD-phase2 | TBD | TBD | LOW | TBD | Inspected (Ph3 scan) | TBD | — |
| 204 | `frontend/src/pages/marketing/Contact.jsx` | jsx | ui | 76 | TBD-phase2 | TBD | TBD | LOW | TBD | Inspected (Ph3 scan) | TBD | — |
| 205 | `frontend/src/pages/marketing/Features.jsx` | jsx | ui | 39 | TBD-phase2 | TBD | TBD | LOW | TBD | Inspected (Ph3 scan) | TBD | — |
| 206 | `frontend/src/pages/marketing/Home.jsx` | jsx | ui | 205 | TBD-phase2 | TBD | TBD | LOW | TBD | Inspected (Ph3 scan) | TBD | — |
| 207 | `frontend/src/pages/marketing/HowItWorks.jsx` | jsx | ui | 39 | TBD-phase2 | TBD | TBD | LOW | TBD | Inspected (Ph3 scan) | TBD | — |
| 208 | `frontend/src/pages/marketing/MarketingLayout.jsx` | jsx | ui | 129 | TBD-phase2 | TBD | TBD | LOW | TBD | Inspected (Ph3 scan) | TBD | — |
| 209 | `frontend/src/pages/marketing/Pricing.jsx` | jsx | ui | 71 | TBD-phase2 | TBD | TBD | LOW | TBD | Inspected (Ph3 scan) | TBD | — |
| 210 | `frontend/src/pages/marketing/Solutions.jsx` | jsx | ui | 33 | TBD-phase2 | TBD | TBD | LOW | TBD | Inspected (Ph3 scan) | TBD | — |
| 211 | `frontend/src/pages/members/Members.jsx` | jsx | ui | 668 | TBD-phase2 | TBD | TBD | LOW | TBD | Inspected (Ph3 scan) | TBD | — |
| 212 | `frontend/src/pages/memberships/MembershipPlans.jsx` | jsx | ui | 567 | TBD-phase2 | TBD | TBD | LOW | TBD | Inspected (Ph3 scan) | TBD | — |
| 213 | `frontend/src/pages/notifications/Notifications.jsx` | jsx | ui | 170 | TBD-phase2 | TBD | TBD | LOW | TBD | Inspected (Ph3 scan) | TBD | — |
| 214 | `frontend/src/pages/organizations/Branches.jsx` | jsx | ui | 345 | TBD-phase2 | TBD | TBD | LOW | TBD | Inspected (Ph3 scan) | TBD | — |
| 215 | `frontend/src/pages/organizations/Organizations.jsx` | jsx | ui | 442 | TBD-phase2 | TBD | TBD | LOW | TBD | Inspected (Ph3 scan) | TBD | — |
| 216 | `frontend/src/pages/payments/Billing.jsx` | jsx | ui | 198 | TBD-phase2 | TBD | TBD | LOW | TBD | Inspected (Ph3 scan) | TBD | — |
| 217 | `frontend/src/pages/payments/Expenses.jsx` | jsx | ui | 143 | TBD-phase2 | TBD | TBD | LOW | TBD | Inspected (Ph3 scan) | TBD | — |
| 218 | `frontend/src/pages/payments/Payments.jsx` | jsx | ui | 297 | TBD-phase2 | TBD | TBD | LOW | TBD | Inspected (Ph3 scan) | TBD | — |
| 219 | `frontend/src/pages/payments/Payroll.jsx` | jsx | ui | 197 | TBD-phase2 | TBD | TBD | LOW | TBD | Inspected (Ph3 scan) | TBD | — |
| 220 | `frontend/src/pages/platform/ActivationKeys.jsx` | jsx | onboarding | 78 | TBD-phase2 | TBD | TBD | HIGH | TBD | Inspected (Ph3 scan) | TBD | — |
| 221 | `frontend/src/pages/platform/Organizations.jsx` | jsx | auth-ui | 144 | TBD-phase2 | TBD | TBD | HIGH | TBD | Inspected (Ph3 scan) | TBD | — |
| 222 | `frontend/src/pages/platform/Plans.jsx` | jsx | auth-ui | 84 | TBD-phase2 | TBD | TBD | HIGH | TBD | Inspected (Ph3 scan) | TBD | — |
| 223 | `frontend/src/pages/platform/PlatformDashboard.jsx` | jsx | auth-ui | 41 | TBD-phase2 | TBD | TBD | HIGH | TBD | Inspected (Ph3 scan) | TBD | — |
| 224 | `frontend/src/pages/platform/PlatformLayout.jsx` | jsx | auth-ui | 56 | TBD-phase2 | TBD | TBD | HIGH | TBD | Inspected (Ph3 scan) | TBD | — |
| 225 | `frontend/src/pages/portal/MemberPortal.jsx` | jsx | ui | 283 | TBD-phase2 | TBD | TBD | LOW | TBD | Inspected (Ph3 scan) | TBD | — |
| 226 | `frontend/src/pages/reports/ReportsEnhanced.jsx` | jsx | ui | 267 | TBD-phase2 | TBD | TBD | LOW | TBD | Inspected (Ph3 scan) | TBD | — |
| 227 | `frontend/src/pages/settings/Settings.jsx` | jsx | ui | 342 | TBD-phase2 | TBD | TBD | LOW | TBD | Inspected (Ph3 scan) | TBD | — |
| 228 | `frontend/src/pages/subscription/Subscription.jsx` | jsx | ui | 180 | TBD-phase2 | TBD | TBD | LOW | TBD | Inspected (Ph3 scan) | TBD | — |
| 229 | `frontend/src/pages/trainers/Trainers.jsx` | jsx | ui | 469 | TBD-phase2 | TBD | TBD | LOW | TBD | Inspected (Ph3 scan) | TBD | — |
| 230 | `frontend/src/pages/workouts/DietPlans.jsx` | jsx | ui | 671 | TBD-phase2 | TBD | TBD | LOW | TBD | Inspected (Ph3 scan) | TBD | — |
| 231 | `frontend/src/pages/workouts/PersonalTraining.jsx` | jsx | ui | 243 | TBD-phase2 | TBD | TBD | LOW | TBD | Inspected (Ph3 scan) | TBD | — |
| 232 | `frontend/src/pages/workouts/WorkoutPlans.jsx` | jsx | ui | 664 | TBD-phase2 | TBD | TBD | LOW | TBD | Inspected (Ph3 scan) | TBD | — |
| 233 | `frontend/src/test/setup.js` | js | other | 5 | TBD-phase2 | TBD | TBD | LOW | TBD | Inspected (Ph3 scan) | TBD | — |
| 234 | `frontend/src/utils/__tests__/dates.test.js` | js | other | 103 | TBD-phase2 | TBD | TBD | LOW | TBD | Inspected (Ph3 scan) | TBD | — |
| 235 | `frontend/src/utils/dates.js` | js | other | 38 | TBD-phase2 | TBD | TBD | LOW | TBD | Inspected (Ph3 scan) | TBD | — |
| 236 | `frontend/src/utils/export.js` | js | other | 31 | TBD-phase2 | TBD | TBD | LOW | TBD | Inspected (Ph3 scan) | TBD | — |
| 237 | `frontend/tailwind.config.js` | js | build | 49 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 238 | `frontend/vercel.json` | json | build | 19 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 239 | `frontend/vite.config.js` | js | build | 18 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 240 | `frontend/vitest.config.js` | js | build | 28 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 241 | `frontend/vitest.rules.config.js` | js | build | 10 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 242 | `netlify.toml` | toml | infra-config | 18 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 243 | `scripts/backup-db.sh` | sh | scripts | 16 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 244 | `scripts/backup-firestore.mjs` | mjs | scripts | 43 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 245 | `scripts/create-temp-admin.mjs` | mjs | scripts | 71 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 246 | `scripts/export-firestore.mjs` | mjs | scripts | 48 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 247 | `scripts/migrate-to-custom-claims.js` | js | scripts | 145 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 248 | `scripts/migrate-to-multi-tenant.js` | js | scripts | 263 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |
| 249 | `scripts/restore-db.sh` | sh | scripts | 11 | TBD-phase2 | TBD | TBD | MED | TBD | Not inspected | TBD | — |

## Phase 3–4 coverage updates (2026-12-05)

- All 73 `frontend/src/**` files → `Inspected (Ph3 scan)` (core files deep-read; pages mechanically inspected).
- Backend integration paths inspected in Phase 4: SecurityConfig, FirebaseAuthProvider, OrgContextService, OwnerRegistrationController, PlatformAdminController, AdminController, SettingsController, AttendanceController, PlanController, MemberController, services/index.js consumers — contract-verified. Remaining backend files stay `Not inspected` pending later phases.
- Phase 5 architecture trace: SecurityConfig, FirebaseTokenFilter/FirebaseAuthProvider, OrgContextService, GymProApplication, application.yml, all 25 controllers (structure), 31 entities/31 repositories (counts+scans), jobs/config/migration packages — architecture-flow inspected.
- Phase 6 security trace: OrgContextService (full), SecurityConfig (full), all 25 controllers (enforcement grep), PaymentGatewayController, PlatformAdminController, AdminController userView, model/User.java, firestore.rules — authz flow inspected.
- Phase 7 DB audit: all 11 Flyway migrations (full read), all 31 entities (@Table↔schema match), repository org-scoping scan, @Transactional/idempotency/webhook/redeem paths, delete paths in Member/Org/Admin controllers, DietPlans.jsx org_id finding, MigrationImportRunner guard — inspected.
- Phase 8 infra audit: ci.yml, vercel.json, firebase.json, netlify.toml (removed), Dockerfile, docker-compose.yml, application.yml, ProductionConfigValidator, RateLimitFilter, MembershipExpiryScheduler, MeController.health, package.json/pom.xml deps, npm audit — inspected.

## Phase 9 deep-inspection coverage updates (2026-12-05)

- **Line-by-line inspected (new)**: `PlanController`, `InvoiceController`, `PtController`, `MemberController`, `AdminController`, `OrgController`, `InventoryController`, `MemberSelfController`, `MemberInvitationController` (redeem path), `ClassController`/`TrainerController` (delete paths), date-parse paths in `PaymentController`/`EquipmentController`/`ExpenseController`/`PayrollController`/`AttendanceController`; frontend `App.jsx`, `ReportsEnhanced.jsx`, `Inventory.jsx`, `PersonalTraining.jsx`, `Billing.jsx`, `Expenses.jsx`, `Payroll.jsx`, `Login.jsx` (logic), plus earlier-session reads of `Members`/`Classes`/`Trainers`/`Branches`/`Organizations`/`WorkoutPlans`/`DietPlans`/`Attendance`/`Payments`/`Dashboard`/`MemberPortal`/`Settings`/`permissions.js`/`AuthContext`/`OrganizationContext`.
- **Defects fixed**: cross-tenant `member_id`/`trainer_id`/`plan_id`/`package_id` validation (P9-1..P9-4), admin user org-scoping + FK-delete 409s (P9-5/P9-7), org slug pre-check + branch `manager_id` normalization/validation (P9-6), date-parse 400s (P9-8), UI trainer selects + `manager_id` blank fix + reports pagination (P9-9..P9-11). See `DEEP_SOURCE_INSPECTION_AUDIT.md`.
- **Still sampled/mechanically scanned (residual gap, honestly reported)**: `Subscription.jsx`, `Notifications.jsx`, platform-admin pages, layout chrome (`Header`/`Sidebar`/`Layout`/`ProtectedRoute`), parts of `Admin.jsx`/`DietPlans.jsx`/`WorkoutPlans.jsx`/`Members.jsx`, `EmailService`, `MigrationImportRunner`, `MembershipPlanController`, `NotificationController`, `SettingsController`, remaining repositories, marketing pages, `scripts/*`, e2e specs (not executed).
- **Tests**: backend unit suite green (Phase9 suite 12/12; 7 DB-backed `@SpringBootTest`s remain BLOCKED locally — Docker down, CI MySQL 8.4 covers); frontend vitest 113/113; lint 0 errors; build PASS.

## Phase 10 final sign-off coverage updates (2026-12-05)

- **Gap closure**: `Subscription.jsx`, `Notifications.jsx`, `PlatformLayout`/`PlatformDashboard`/`PlatformOrganizations`/`PlatformPlans`/`ActivationKeys`, `Layout`/`Sidebar`/`Header`/`ProtectedRoute`, `lib/notifications.js`, `Admin.jsx` provisioning path, `EmailService`, `MigrationImportRunner`, `MembershipPlanController`, `NotificationController`, `SettingsController`, all 7 `scripts/*`, `e2e/helpers.js` — inspected. Marketing pages sampled (static). Residual sampled-not-line-read items honestly listed in `FINAL_AUDIT_REPORT.md` §12.
- **P1 re-verification**: PlanController/InvoiceController/PtController cross-tenant validation confirmed post-authz, orgId from validated membership only.
- **Naming migration**: 38 files renamed to descriptive names; all references updated; zero stale stems; `FILE_NAMING_AND_REFERENCE_MIGRATION.md` written.
- **Final verdict**: CONDITIONAL PASS — `FINAL_AUDIT_REPORT.md`. Backend 203 run/196 pass/7 DB-blocked; frontend 113/113; rules 165/165; Playwright unauth 39 pass/6 skip; lint 0 errors; build PASS.
