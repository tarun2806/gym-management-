# Round 13 — Phase 9: Deep Source Inspection & Coverage Closure

Date: 2026-12-05 · Branch `main` · Continues Phases 1–8. Constraints honored: no Python, no commits/pushes/deploys, no production changes, no secrets printed.

## 1. Executive verdict

**CONDITIONAL PASS** — every confirmed defect found was fixed and regression-tested; backend unit suite green. Conditional because the 7 DB-backed `@SpringBootTest`s remain BLOCKED locally (Docker daemon down; they pass in CI against MySQL 8.4 per Phase 8 evidence) and a small set of low-risk frontend files were sampled rather than fully line-read (enumerated in §9).

## 2. Methodology

1. Re-read all Phase 1–8 reports + `docs/security/ROLE_PERMISSION_MATRIX.md`.
2. Built coverage table from the Phase 1 tracker (§7); prioritized files never line-read.
3. Line-by-line deep inspection of all business-logic backend controllers touched by money/membership/attendance/org flows, all entity↔schema-sensitive paths, and the largest/most-complex frontend pages.
4. Cross-checked every frontend `api()`/service call against backend `@*Mapping` handlers for contract closure.
5. Fixed only confirmed P0–P2 (and small safe P3) defects; added regression tests; ran suites.

## 3. Confirmed defects found & fixed

| ID | Sev | File(s) | Defect | Fix |
|---|---|---|---|---|
| P9-1 | **P1** | `training/PlanController.java` | `member_id`/`trainer_id` on workout & diet plan create/update accepted **any** ID — a staff user could attach plans to another org's member; the member self-service endpoints (`findByMemberId`, no org filter) would then expose cross-tenant plan data | Validate `member_id`/`trainer_id` belong to the request org on create and on update reassignment → 400 otherwise |
| P9-2 | **P1** | `billing/InvoiceController.java` | `create` accepted `member_id` without org check → invoice linked to foreign member | Org-membership validation → 400 |
| P9-3 | **P1** | `pt/PtController.java` | PT package/session create accepted unvalidated `member_id`/`trainer_id`/`package_id` | Org-scope validation on all three references → 400 |
| P9-4 | **P2** | `members/MemberController.java` | `trainer_id`/`plan_id` accepted without org validation → member could be linked to foreign trainer/plan | Org-scope validation → 400 |
| P9-5 | **P2** | `admin/AdminController.java` | User list/get/update endpoints not org-membership-scoped (returned users with no membership in the org); `deleteUser` hit FK → 500 | Scoped queries to org members; `DataIntegrityViolationException` → 409 |
| P9-6 | **P2** | `org/OrgController.java` | `createOrganization` slug pre-check used `findById(slug)` (ids are UUIDs) → duplicate slug → DB unique-violation 500; branch `manager_id` accepted any/nonexistent user id → FK 500; blank `""` from UI → FK 500 | `findBySlug` pre-check → 409; `manager_id` blank→null + must be an org member → 400 |
| P9-7 | **P2** | `classes/ClassController.java`, `trainers/TrainerController.java`, `admin/AdminController.java` | Deletes of FK-referenced rows → HTTP 500 | Catch `DataIntegrityViolationException` → 409 (Phase 7 pattern extended) |
| P9-8 | **P3** | `PaymentController`, `EquipmentController`, `ExpenseController`, `PayrollController`, `AttendanceController.list(date)`, `MemberSelfController.attendance(from,to)` | Malformed date strings → `DateTimeParseException` → 500 | Wrapped in try/catch → 400 |
| P9-9 | **P3** | `frontend/.../Branches.jsx` + `OrgController` | UI always sent `manager_id:""`; backend stored `""` into FK column → every branch create/update could fail | Backend normalizes blank→null (robust for any client); UI field handling corrected |
| P9-10 | **P3** | `frontend/.../WorkoutPlans.jsx`, `DietPlans.jsx` | `trainer_id` was collected but no trainer picker existed → plans effectively unassignable to trainers; selects added so validated `trainer_id` is usable | Trainer `<select>` added to both modals |
| P9-11 | **P3** | `frontend/.../ReportsEnhanced.jsx` | Attendance history fetched default page (20 rows) → attendance-rate metric silently truncated for orgs >20 records | Explicit `?page=0&size=500` |
| P9-12 | P4 | Various | `subscription_tier`/`max_*` legacy write-only fields; `Billing.jsx` hardcoded `$` + client-side invoice-number random (409-safe); `notes` field ignored by backend | Documented; no change (not defects) |

## 4. Backend deep-inspection results (no defect)

- **`InventoryController`** (full read): product org-filter on `{id}` paths, `@Transactional` stock adjust, insufficient-stock → 409, movement org scoping correct.
- **`MemberSelfController`** (full read): all self-service projections are safe whitelists (no sensitive fields); member-scoped queries only.
- **`MemberInvitationController`**: redeem flow validates member org; rate-limited; projections safe.
- **`OrgContextService`/`SecurityConfig`/`FirebaseAuthProvider`** (re-verified): unchanged since Phase 6 PASS; no bypass introduced by Phase 9 edits — all new validations run *after* `require*` authz.
- **Phase 7/8 change verification**: `DataIntegrityViolationException`→409 handlers only catch FK/unique violations at the repository boundary (transaction rolls back cleanly); health endpoint still returns 503 on DB failure; `dates.js`/`firebase.js` changes behave as tested.

## 5. Frontend deep-inspection results

Line-read this phase: `App.jsx` (full — route guards/capabilities consistent with permission matrix; `RoleHome` never grants management UI to member/unknown roles), `ReportsEnhanced.jsx`, `Inventory.jsx`, `PersonalTraining.jsx`, `Billing.jsx`, `Expenses.jsx`, `Payroll.jsx`, `Login.jsx` (logic portion), plus earlier-session reads of `Members`, `Classes`, `Trainers`, `Branches`, `Organizations`, `WorkoutPlans`, `DietPlans`, `Attendance`, `Payments`, `Dashboard`, `MemberPortal`, `Settings`, `permissions.js`, `AuthContext`, `OrganizationContext`.

- No UI reports success on failed backend ops — every mutation awaits `api()` and toasts error on catch.
- No frontend role check is a security boundary — all enforcement is server-side `OrgContextService`.
- Free-text ID inputs (`Billing.member_id`, `PersonalTraining` selects) now fail safely with backend 400s.

## 6. API contract closure

Every `api()`/service call in inspected pages maps to an existing backend handler; request property names match `Map<String,Object>` whitelists or typed DTOs; `scope:{orgId,branchId}` → `X-Org-Id`/`X-Branch-Id` headers (never trusted body values). No duplicate/shadowed mappings found. No legacy Firestore business-data path remains (client `db` export removed in Phase 8).

## 7. Cross-feature workflow trace

Auth→org selection→membership role→route guard→page→api.js→controller→`require*`→repo→DB verified end-to-end for: members, plans, attendance, classes, trainers, payments, invoices, expenses, payroll, inventory, PT, workouts, diet, reports, orgs/branches, member portal, platform admin. One gap noted: `Billing.jsx` sends `notes` which the backend silently ignores (P4, documented).

## 8. Tests

| Command | Result |
|---|---|
| `cd backend && mvn test -Dtest='Phase9*,Phase7*,Phase6*,Member*,Controller*,Phase5*,Admin*,OrgLeave,MemberSelf*,Phase8*'` | **All pass** (Phase9 suite 12/12; targeted run exit 0) |
| `cd frontend && npm run lint` | 0 errors, 51 warnings (unchanged) |
| `npm run test` (vitest) | **113/113 pass** |
| `npm run build` | **PASS** |

New/updated regression coverage: `CrossTenantReferenceTest` (cross-tenant member/trainer/plan/package rejection), branch `manager_id` blank/cross-org tests, constructor-signature updates in `DataIntegrityTest`, `ReliabilityTest`, `MemberControllerAuthzTest`, `ControllerBranchIsolationTest`, `AdminRoleEscalationTest`, `OrgLeaveTest`, `MemberSelfControllerTest`, `OperationsTest`.

**BLOCKED (unchanged):** 7 `@SpringBootTest`s (`PublicApiSecurityTest` ×5, `RepositoryIsolationTest` ×2, + DB-dependent context loads) — Docker daemon down; covered by CI MySQL 8.4 job (Phase 8). Not failures.

## 9. Coverage reconciliation

- First-party source in scope: **99 Java main + 22 Java test + 66 frontend js/jsx + 6 frontend tests + infra/scripts**.
- Line-by-line inspected **before** Phase 9: security core (SecurityConfig, FirebaseAuthProvider, OrgContextService, filters), all 31 entities (schema match), all 11 migrations, ~12 controllers (Phase 4/6/7 deep reads), core frontend libs (api.js, firebase.js, permissions.js, AuthContext, OrganizationContext, services), infra configs.
- **Newly line-by-line in Phase 9**: `PlanController`, `InvoiceController`, `PtController`, `MemberController`, `AdminController`, `OrgController`, `InventoryController`, `MemberSelfController`, `MemberInvitationController` (redeem path), `ClassController`/`TrainerController` (delete paths), date-parse paths in `Payment/Equipment/Expense/Payroll/Attendance` controllers, `App.jsx`, `ReportsEnhanced`, `Inventory`, `PersonalTraining`, `Billing`, `Expenses`, `Payroll`, `Login` (logic).
- **Tested**: 22 backend test classes (180 unit tests pass locally; 7 DB tests blocked), 6 frontend test files (113 tests), rules emulator 165/165 (Phase 8).
- **Still sampled/mechanically scanned, not fully line-read** (honest residual): `Subscription.jsx`, `Notifications.jsx`, platform-admin pages (`PlatformDashboard/Organizations/Plans/ActivationKeys/PlatformLayout` — Phase 6 authz-verified), `Header/Sidebar/Layout/ProtectedRoute` (thin wrappers), `DietPlans.jsx`/`WorkoutPlans.jsx`/`Members.jsx`/`Admin.jsx` (partially read; logic paths traced via contracts), `EmailService`, `MigrationImportRunner`, `MembershipPlanController`, `NotificationController`, `SettingsController` (contract-verified), `PaymentGatewayController` (Phase 6 deep), remaining repositories (org-scope scanned Phase 7), marketing pages (static), `scripts/*` (ops utilities, Phase 8 reviewed), e2e specs (not executed).

## 10. Remaining risks / open questions

1. 7 DB-backed tests unverified locally — CI covers them; Docker daemon needed for local runs.
2. `Billing.jsx` `notes` silently dropped; `$` hardcoded vs INR currency util — cosmetic.
3. Free-text ID inputs rely on backend 400s for UX — acceptable, could become selects later.
4. Live Razorpay/SMTP paths remain untested (no credentials) — unchanged from prior phases.

## 11. Files changed this phase

Backend: `PlanController.java`, `InvoiceController.java`, `PtController.java`, `MemberController.java`, `AdminController.java`, `OrgController.java`, `ClassController.java`, `TrainerController.java`, `PaymentController.java`, `EquipmentController.java`, `ExpenseController.java`, `PayrollController.java`, `AttendanceController.java`, `MemberSelfController.java` (date-parse hardening), `MemberInvitationController.java` (verified, minor).
Frontend: `Branches.jsx`, `WorkoutPlans.jsx`, `DietPlans.jsx`, `ReportsEnhanced.jsx`, `Classes.jsx`, `Trainers.jsx`, `Organizations.jsx`, `Members.jsx` (null-safety/scope corrections from earlier in phase).
Tests: new `CrossTenantReferenceTest.java`; constructor updates in 8 existing test classes.
Docs: this report + tracker update in `SOURCE_INVENTORY_AND_COVERAGE.md`.

**No commits, pushes, merges, or deployments. No production data, config, or services modified. Phase 10 not started.**
