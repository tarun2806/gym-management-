# Phase 1 Report — Identity & Authorization Defect Fixes

Date: 2026-12-04 · Scope: defects D1–D4 from `docs/audit/PHASE_0_BASELINE_REPORT.md` / `DEFECT_REGISTER.md`

## Verdict: 3 confirmed defects fixed, 1 verified safe. No regressions.

| Defect | Verdict | Severity |
|---|---|---|
| D1 — nondeterministic membership resolution | **CONFIRMED & FIXED** | Medium |
| D2 — email-vs-UID identity handling | **VERIFIED SAFE — no defect** | Low |
| D3 — role-change authorization gap | **CONFIRMED & FIXED** | Medium |
| D4 — invite redeem downgrades existing role | **CONFIRMED & FIXED** | Medium |

## D1 — Nondeterministic role resolution (FIXED)

**Root cause.** `OrganizationMembership` unique key includes `branch_id`, so one Firebase UID can legitimately hold several active memberships in the same org (e.g. staff@branchA + trainer@branchB). `OrgContextService.requireMembership` filtered by org and took the first stream element — resolution depended on DB/JDBC row order.

**Fix.** `requireMembership` now picks deterministically (`OrgContextService.java:69-82`):
1. Membership whose branch matches the `X-Branch-Id` request header
2. Org-wide membership (`branch_id` null)
3. Highest-privilege role (`ROLE_RANK`), then branch id for stability

**Impact.** None on API contract; same-org multi-branch users now get a stable, documented role. Branch-scoped reads/writes unchanged.

## D2 — Email vs UID identity (VERIFIED SAFE)

`FirebaseTokenFilter` authenticates solely on the verified Firebase ID token → `AppUserPrincipal.uid`. `MeController` and all org scoping key off `uid` + `organization_memberships.user_id`. Email is used only for display and member-record linking (`Member.userId` ↔ `uid`), never as an authorization key. No code path grants privileges by email match. **No change required.**

## D3 — Role-change authorization gap (FIXED)

**Root cause.** `AdminController.setRole` validated that the *caller* may assign the *new* role, but never checked the target's *current* role. An `org_admin` could therefore demote an `org_owner` (or another `org_admin`) to `member`/`staff` — a privilege-integrity violation.

**Fix.** Before applying the change, if the target currently holds `org_owner` or `org_admin`, only an `org_owner` caller may modify it (`AdminController.java:74-80`).

**Impact.** `org_admin` retains full management of staff/trainer/member roles; owner/admin roles are owner-only to change. No API or schema change.

## D4 — Invite redeem silently downgrades role (FIXED)

**Root cause.** `MemberInvitationController.redeem` unconditionally executed `om.setRole("member")` on the existing `uid:org` membership — a user who was already a trainer/staff in that org would be silently demoted when redeeming a member self-service invite. It also overwrote `branchId` unconditionally.

**Fix.** Redeem now only sets `role="member"` when the role is null/blank/`member`, and only fills `branchId` when unset (`MemberInvitationController.java:152-170`). Member invites still never *elevate* — role remains hardcoded to `member` for new memberships.

**Impact.** Existing higher-privilege memberships are preserved; replay/expired/revoked invite guards unchanged (already atomic via `redeem` query).

## Files changed

- `backend/.../auth/OrgContextService.java` — deterministic membership resolution (D1)
- `backend/.../admin/AdminController.java` — current-role protection in `setRole` (D3)
- `backend/.../memberinvite/MemberInvitationController.java` — role/branch preservation on redeem (D4)
- Tests: `OrgContextServiceTest` (+2), `AdminRoleEscalationTest` (+2), `MemberInvitationTest` (+1)

## Tests added

| Test | Defect |
|---|---|
| `multipleMembershipsSameOrg_resolvesDeterministically` | D1 — staff@A vs trainer@B → deterministic pick |
| `orgWideMembershipPreferredOverBranchMembership` | D1 — org-wide membership wins over branch-scoped |
| `orgAdminCannotDemoteOrgOwner` | D3 — admin → owner demotion blocked (403) |
| `orgAdminCannotDemoteOrgAdmin` | D3 — admin → admin demotion blocked (403) |
| `redeemPreservesExistingHigherRole` | D4 — trainer stays trainer after member-invite redeem |

Required multi-gym scenario (same UID = trainer in Gym A, member in Gym B) is covered by the per-org membership model plus `RepositoryIsolationTest`/`orgWideSeesBothBranchesBranchScopedDoesNot` integration tests — role resolution is always per selected org (`X-Org-Id`), never highest-across-orgs.

## Actual test results (executed this session)

| Suite | Result |
|---|---|
| Backend `mvn test` | **113/113 PASS** (108 baseline + 5 new) |
| Frontend `vitest` | **113/113 PASS** (unchanged) |
| Playwright | Not re-run — backend-only changes; frontend untouched. Last verified 67/67 on isolated `gympro_it` |

Note: `@SpringBootTest` context tests require local MySQL (`localhost:3307`, Docker `gympro-mysql`) — the suite was run with the container up. `backend/.env` still points at the new TiDB cluster with an unresolved credential issue (owner action pending); tests use the `application.yml` default/local DSN.

## Remaining risks / deferred work

- **R1**: `setRole` allows `org_owner` to demote themselves — acceptable (ownership transfer is an owner prerogative) but worth a dedicated transfer workflow later.
- **R2**: `X-Branch-Id` header is client-supplied; it only *selects* among memberships the user already holds — it cannot grant access to a branch they aren't a member of. Verified safe by design; no fix needed.
- **R3**: Playwright E2E not re-executed this phase (no frontend change). Recommend re-running before next release.
- **Deferred**: plan quotas (V9 migration), Razorpay/SMTP activation, backup drill — all owner decisions, unchanged.

## Git status

Uncommitted working-tree changes only (3 backend files + 3 test files + docs). **No commit/push/deploy performed** — awaiting approval.
