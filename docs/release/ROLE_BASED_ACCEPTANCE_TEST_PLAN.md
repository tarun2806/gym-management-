# GymPro — Role-Based Acceptance Test Plan

Date: 2026-12-05 · Source of truth: `docs/security/ROLE_PERMISSION_MATRIX.md` + Round 13 RBAC audit (`docs/audit/RBAC_AND_SECURITY_AUDIT.md`).

**Execution rules**: run only against an explicitly authorized environment (isolated test backend `E2E_API_BASE_URL` or supervised production acceptance). Never create records in production outside the approved acceptance org. Authenticated Playwright specs self-skip without `E2E_*` credentials; helpers refuse the dev backend (`:8090`) and require `E2E_DB_NAME=gympro_it` for destructive ops.

## 1. Role matrix summary

| Role | Landing | Can do | Cannot do |
|---|---|---|---|
| platform_admin | `/platform` console | Orgs, plans, activation keys, suspend/reactivate, metrics | Tenant business data (no org membership → no tenant access) |
| org_owner | `/` Dashboard | Everything in org incl. admin, ownership transfer, subscription | Other orgs; platform admin functions |
| org_admin | `/` Dashboard | Members, plans, classes, payments, reports, admin users (delegated) | Ownership transfer, org delete, platform functions |
| branch_manager | `/` Dashboard (branch-scoped) | Ops + finance within assigned branch(es) | Other branches' records; org settings; user admin |
| trainer | `/` Dashboard | Plans/diet/workouts/PT assigned to them, own schedule | Members admin, payments, reports, settings |
| staff | `/` Dashboard | Front-desk ops: attendance, classes, members (view/manage per matrix) | Admin, payroll, org settings, plan admin |
| member | `/` MemberPortal | Own profile, bookings, attendance, payments, invoices, plans | All management pages/APIs |

## 2. Per-role acceptance checklist

For each role account verify: login → correct landing → permitted pages render real data → permitted writes succeed → forbidden pages redirect to `/` → forbidden API calls return 403/404 → branch/org scoping respected → logout.

### platform_admin
- [ ] `/platform` loads metrics; organizations/plans/activation-keys pages work
- [ ] Generate activation key → raw key shown once → redeemable by new owner
- [ ] Suspend org → owner loses back-office access → reactivate restores
- [ ] Cannot access tenant routes (`/members` etc.) without membership → redirected

### org_owner
- [ ] All management pages + `/admin`, `/settings`, `/subscription`, `/organizations`, `/branches`
- [ ] Create org/branch/member/trainer/plan/class/payment/invoice/expense/payroll/inventory item
- [ ] Transfer ownership; deactivate/reactivate users; view system logs
- [ ] Subscription checkout flow (if Razorpay configured) or dormant state shown honestly

### org_admin
- [ ] Same operational pages as owner **except**: ownership transfer, org deletion, platform functions → 403
- [ ] Manage users/memberships within role ceiling (cannot grant org_owner)

### branch_manager
- [ ] Sees only assigned branch data on list endpoints (members, attendance, payments, classes)
- [ ] Cannot read/write other-branch records → 404/empty
- [ ] No access to `/admin`, `/settings`, org-level reports

### trainer
- [ ] Workout/diet plans, PT sessions for own assignments
- [ ] Cannot list/manage members, payments, reports → 403

### staff
- [ ] Attendance check-in/out, class bookings, member lookup
- [ ] No admin/payroll/settings access → 403

### member
- [ ] MemberPortal only: own attendance, payments, invoices, bookings, plans
- [ ] Any `/api/members*` management call → 403; `/api/me/*` returns own data only

## 3. Negative security tests (run for every role where applicable)

| # | Test | Expected |
|---|---|---|
| N1 | `GET /api/members` with `X-Org-Id` of foreign org | 403 (no membership) |
| N2 | Read/update/delete record ID belonging to other org | 404 (org-filtered) |
| N3 | branch_manager reads other-branch member/attendance/payment | filtered/404 |
| N4 | POST plan/invoice/PT-session with foreign `member_id`/`trainer_id`/`package_id`/`plan_id` | **400** (Phase 9 fix) |
| N5 | staff/trainer attempts admin endpoint (`/api/admin/*`) | 403 |
| N6 | member attempts management endpoint | 403 |
| N7 | PATCH membership role to `org_owner`/`platform_admin` as non-owner | 403 |
| N8 | Replay/forged activation key (used, expired, revoked) | 409/400 |
| N9 | Expired/revoked member invitation redeem | 400/409 |
| N10 | Tampered `X-Org-Id` without membership | 403 |
| N11 | Payment webhook with bad signature | 401/403, no state change |
| N12 | Duplicate payment submit (same Idempotency-Key) | single record, no double-charge |
| N13 | Suspended org: owner login → back-office calls | blocked per entitlement gate |
| N14 | `DELETE` FK-referenced member/branch/org/class/trainer/user | 409 not 500 |
| N15 | Malformed date params (`?date=abc`, `from=xyz`) | 400 not 500 |

## 4. Execution mapping

- **Automated**: `OperationsTest`, `DataIntegrityTest`, `ReliabilityTest`, `InfrastructureReliabilityTest`, `CrossTenantReferenceTest`, `ReliabilityTest`(authz), `MemberControllerAuthzTest`, `ControllerBranchIsolationTest`, `AdminRoleEscalationTest`, `OrgLeaveTest`, `MemberSelfControllerTest`, `PublicApiSecurityTest`, `RepositoryIsolationTest` (last two need MySQL — CI/local Docker).
- **Playwright authenticated**: `roles-admin-bm.spec.js`, `crud.spec.js`, `journeys.spec.js`, `auth-security.spec.js` — require `E2E_*` env.
- **Manual acceptance**: platform-admin flows, subscription checkout, invite email delivery, suspend/reactivate UX.

## 5. Pass criteria

All role-positive flows succeed; every negative test returns the expected status; zero 5xx on invalid input; no cross-tenant data visible in any list or detail response.
