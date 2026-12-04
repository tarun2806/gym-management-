# Phase 3 Report — Organization Roles, Permissions & Access Control

Date: 2026-12-04 · Baseline: backend 118/118, frontend 113/113 (Phase 2)
Result: **backend 124/124, frontend 113/113** — 4 new defects found & fixed, 6 regression tests added.

## Step 1 — Role model (verified)

- Identity = Firebase UID (`AppUserPrincipal.uid`). Email is never an authz key (Phase 1, D2).
- Authorization = `organization_memberships` rows (`userId:orgId`), role + optional `branchId` + `status`.
- `platform_admin` is a **user flag** (`users.platform_admin`), set only via `PLATFORM_ADMIN_EMAILS` env allow-list on verified email — completely independent of org memberships (Phase 2 verified).
- Roles: `platform_admin` (flag only, never assignable), `org_owner`, `org_admin`, `branch_manager`, `staff`, `trainer`, `member`.
- `OrgContextService` resolves the membership for the **selected org only** (`X-Org-Id` header → filter → deterministic pick per Phase-1 D1: branch-header match → org-wide → role rank → branch id). Membership must be `status=active`.
- Every org endpoint calls `requireMembership`/`requireRole`/role-group helper; `checkOrgStanding` additionally enforces org suspension + subscription entitlement.

## Step 2 — Permission matrix (derived from actual `require*` calls, not names)

Role groups in `OrgContextService`: `BACKOFFICE` = owner, admin, manager, staff, trainer · `OPS` = owner, admin, manager, staff · `FINANCE` = owner, admin · `SETTINGS`/`PLAN_ADMIN` = owner, admin, manager · `PLAN` (workout/diet) = owner, admin, manager, trainer.

| Area | member | trainer | staff | branch_manager | org_admin | org_owner |
|---|---|---|---|---|---|---|
| Dashboard | self (/api/me) | ✔ | ✔ | ✔ | ✔ | ✔ |
| Members CRUD | self record only | read-ish via invite flows | ✔ OPS | ✔ | ✔ | ✔ |
| Trainers | — | PT/session scope | ✔ | ✔ | ✔ | ✔ |
| Attendance | — | — (OPS excludes trainer) | ✔ | ✔ | ✔ | ✔ |
| Classes | — | book/view own | ✔ | ✔ | ✔ | ✔ |
| Equipment/Inventory | — | — | ✔ | ✔ | ✔ | ✔ |
| Payments/Invoices/Expenses/Payroll | — | — | read on some | read on some | ✔ FINANCE | ✔ |
| Membership plans | — | — | — | ✔ PLAN_ADMIN | ✔ | ✔ |
| Workout/diet plans | — | ✔ PLAN | ✔ | ✔ | ✔ | ✔ |
| Reports | — | — | partial | partial | ✔ | ✔ |
| Org settings | — | — | — | ✔ SETTINGS | ✔ | ✔ |
| Role/user management (`/api/admin`) | — | — | — | memberships list only | ✔ (non-elevated targets) | ✔ full |
| Platform vendor (`/api/platform`) | — | — | — | — | — | — (platform_admin flag only) |

Observed asymmetries (documented, not changed — see Risks): trainer excluded from `OPS_ROLES` (no attendance/member admin), staff excluded from finance writes, `branch_manager` excluded from finance.

## Step 3 — Org-level authorization: VERIFIED

- Role resolved for selected org only; client `X-Org-Id` is a selector, never proof — membership must exist & be active or 403.
- No cross-org role bleed: memberships are per `userId:orgId`; required multi-gym scenario (trainer@GymA / member@GymB) resolves correctly per selection (Phase-1 tests + `RepositoryIsolationTest`).
- Platform admins follow the separate `/api/platform` path (Phase 2); org endpoints still require an org membership.

## Step 4 — Branch-level authorization: VERIFIED

- `membership.branchId != null` pins the member to that branch: `resolveBranchId` rejects writes targeting other branches (403); `canSeeBranch`/`readBranchScope` filter reads.
- Org-wide memberships (`branchId` null) see the whole org; client branch ids validated via `branchRepository.findByOrganizationId` (400 on foreign branch).
- `X-Branch-Id` header only *selects among memberships the user already holds* (Phase-1 D1) — cannot grant access.
- Ambiguity resolved in Phase 1; no weakening introduced.

## Step 5 — Role management: 4 defects found & fixed

All in `AdminController` — the Phase-1 D3 fix covered `setRole` only; sibling endpoints had the same flaw class:

| ID | Severity | Defect | Fix |
|---|---|---|---|
| P3-1 | **High** | `addMember` did `save()` on id `userId:orgId` — JPA merge **overwrote existing memberships**, letting org_admin silently demote org_owner (bypassed D3). Client `branch_id` was also unvalidated. | 409 if membership exists ("use role endpoint"); `branch_id` validated via `resolveBranchId` |
| P3-2 | **High** | `setStatus` let org_admin **suspend the org_owner's** membership → owner lockout | `assertCanModifyElevated` — elevated targets owner-only |
| P3-3 | **High** | `setUserStatus`/`deleteUser`/`upsertUser` let org_admin **suspend or delete the owner's global User row** (cross-org impact) | `assertCanManageUser` — elevated-membership targets owner-only |
| P3-4 | **Medium** | `GET /admin/logs` returned top-50 logs across **all orgs** — cross-tenant audit leak | New repo query `findTop50ByOrgIdOrderByCreatedAtDesc(orgId)` |

Also tightened `setRole`: elevated *new* roles now uniformly require org_owner caller (previously split across two checks — same effective policy, clearer code).

Last-owner protection: **not implemented** — an org_owner can demote/suspend/delete themselves or the last other owner. Documented as remaining risk R1 (needs product decision on ownership transfer).

## Step 6 — Frontend permissions: VERIFIED (unchanged)

`permissions.js` capability map mirrors backend role groups; `ProtectedRoute`/nav hide UI by effective role; org/branch switching reloads `OrganizationContext`. UI hiding is cosmetic — backend `requireRole` is authoritative on every endpoint. No changes needed.

## Step 7/8 — Tenant-isolation regression tests (executed)

New tests in `AdminRoleEscalationTest` (+6 → 13 total):
- Scenario C: admin demote owner — already covered (D3) + new suspend/delete/upsert variants
- Scenario F-adjacent: `addMember` foreign `branch_id` → 400; existing-membership overwrite → 409
- Logs org-scoping verified
- Scenarios A/B/D/E already covered by `OrgContextServiceTest`, `MemberControllerAuthzTest`, `RepositoryIsolationTest`, `PlatformAdminAccessTest` (Phase 2: owner→platform 403)

| Suite | Phase 2 | Phase 3 |
|---|---|---|
| Backend `mvn clean test` | 118/118 | **124/124 PASS** |
| Frontend `vitest` | 113/113 | **113/113 PASS** |
| Playwright | 67/67 prior | Not re-run — no frontend changes |

## Files changed

- `backend/.../admin/AdminController.java` — P3-1..P3-4 fixes + helpers
- `backend/.../repository/SystemLogRepository.java` — org-scoped query
- `backend/.../AdminRoleEscalationTest.java` — +6 tests, stubbable branchRepo
- `docs/audit/DEFECT_REGISTER.md`, this report

**No migrations, no schema changes, no secrets.**

## Remaining risks

- **R1**: No last-owner protection — owner can remove/demote the final `org_owner`. Recommend a follow-up: block role/status/delete on the last active owner membership.
- **R2**: `deleteUser` removes the global `User` row for all orgs — now protected for elevated targets only; an org_admin can still delete a user who belongs to *other* gyms too. Recommend scoping user deletion or requiring owner for any cross-org user.
- **R3**: `"platform_admin"` strings inside org role lists are dead config (no such membership role can exist) — harmless, could be cleaned up.
- **R4**: Role-group asymmetries (trainer∉OPS, staff∉FINANCE) are intentional-looking but undocumented in product terms — owner should confirm.
- **R5**: Playwright not re-run (backend-only changes).

## Git status

Uncommitted working-tree changes only. **No commit/push/deploy** — awaiting approval.
