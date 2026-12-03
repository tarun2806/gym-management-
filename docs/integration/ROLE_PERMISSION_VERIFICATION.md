# Role & Permission Verification — Phase 4C

## Roles that actually exist (from code, not assumed)

| Role | Source | Scope |
|---|---|---|
| Platform admin | `PLATFORM_ADMIN_EMAILS` env → promoted in `FirebaseTokenFilter`/user sync | Cross-tenant `/api/platform/*`, `/api/admin/*` |
| Organization owner | `owner_id` on organization + membership role | Full org + branch management |
| Org admin | membership role `ADMIN`/`OWNER` variants in `memberships` | Org-wide ops |
| Branch manager | membership pinned to `branch_id` | Branch-scoped ops |
| Trainer | membership role `TRAINER` | Training/plan features |
| Staff | membership role `STAFF` | Day-to-day ops |
| Member | membership role `MEMBER` | Self-service `/api/me/*` only |

Exact role strings enforced in `OrgContextService` + controller `@PreAuthorize`-style checks; membership rows in MySQL are authoritative (not JWT claims alone).

## Enforcement points (verified)

- `OrgContextService`: resolves org from `X-Org-Id` header + membership; rejects non-members; validates `X-Branch-Id` belongs to org; pins branch-scoped members to their branch; enforces org suspension + subscription entitlement.
- `FirebaseTokenFilter`: verifies token, syncs user, loads memberships.
- Every business controller calls `OrgContextService` (audited previously — only `/api/me` and public paths exempt).

## Test evidence (executed — 108/108 backend suite)

| Suite | Tests | Covers |
|---|---|---|
| `ControllerBranchIsolationTest` | 21 | Cross-branch access denied |
| `RepositoryIsolationTest` | 2 | Org-scoped repository queries |
| `MemberControllerAuthzTest` | 6 | Member CRUD authorization |
| `AdminRoleEscalationTest` | 5 | Privilege escalation blocked |
| `OrgContextServiceTest` | 8 | Org/branch resolution rules |
| `SubscriptionEnforcementTest` | 4 | Entitlement gates |
| `OwnerRegistrationTest` | 9 | Activation-key owner provisioning |
| `MemberInvitationTest` + `MemberSelfControllerTest` | 11+11 | Invite flow, member self-scope |

## Live verification

- Unauthenticated → 401 on all protected endpoints (verified on Render).
- Tenant isolation is **backend-enforced** (repository queries + service checks), not merely hidden in UI — confirmed by isolation test suites.
- Cross-org access requires valid membership in target org; `X-Org-Id` for a non-member org is rejected.

## Not verified here

- Per-role UI matrix on the deployed frontend (needs logged-in sessions per role — E2E covered this locally: 67 Playwright tests, 7 roles, against `gympro_it`).

## Verdict

**Verified working** — RBAC + tenant isolation enforced server-side with dedicated test coverage.
