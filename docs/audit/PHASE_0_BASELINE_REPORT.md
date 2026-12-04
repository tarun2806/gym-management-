# Phase 0 — Discovery & Baseline Report

Date: 2026-10-04 · Scope: discovery only, zero code changes.

## Repository inventory

| Area | Contents |
|---|---|
| `frontend/` | React 19 JS/JSX + Vite + Tailwind SPA; `src/lib/api.js` (token+tenant headers), `firebase.js`, AuthContext, OrganizationContext, ~30 pages |
| `backend/` | Spring Boot 3.5.6 / Java 25; 25 controllers, ~110 endpoints; `security/` (FirebaseTokenFilter, FirebaseAuthProvider, SecurityConfig, RateLimitFilter), `auth/OrgContextService`, `config/ProductionConfigValidator` |
| `backend/src/main/resources/db/migration/` | Flyway V1–V8 (immutable, validated) |
| `docs/` | audit, architecture*, security, testing*, deployment, release, integration, features, qa (from phases 1–7) |
| `server/` | legacy Express code — dead, not deployed |
| CI | `.github/workflows/ci.yml` — validate-only (mvn test + frontend lint/build/vitest) |
| Deploy | Vercel (`frontend/vercel.json`) + Render (`backend/Dockerfile`) — both LIVE |

## Live endpoints (verified today)
- Frontend: https://gympro-taupe-ten.vercel.app → 200
- Backend: https://gympro-backend-0owr.onrender.com/api/health → 200

## Test baseline (executed this week, no code changes since)
- Backend `mvn test`: **108/108 PASS**
- Frontend `vitest`: **113/113 PASS** · lint 0 errors · build PASS
- Playwright E2E: **67/67** on isolated `gympro_it` (7 Firebase roles)

## Critical identity design — verification vs requirements

| Requirement | Status | Evidence |
|---|---|---|
| Firebase UID = identity | ✅ | `FirebaseTokenFilter` verifies token → resolves/creates `users` row by uid |
| Separate platform scope | ✅ | `users.platform_admin` boolean; bootstrapped ONLY from server-side `PLATFORM_ADMIN_EMAILS` env (`FirebaseTokenFilter:72-77`); profile update explicitly blocks writing it (`MeController:~203`) |
| Platform independent of org membership | ✅ | platform checks don't consult memberships; `/api/platform/*` gated separately |
| Per-org roles for same UID | ✅ | `organization_memberships` rows keyed `(user_id, organization_id, branch_id)` — one row per org/branch with own `role` |
| Role resolved for SELECTED org only | ✅ | `OrgContextService.requireMembership(orgId)` filters memberships by `X-Org-Id` + `status=active` — never "highest role across orgs" |
| Branch restriction | ✅ | `branch_id` on membership; `OrgContextService` validates `X-Branch-Id` ∈ org and pins branch-scoped members |
| No self role-escalation | ✅ | `AdminRoleEscalationTest` (5 tests); role changes only via authorized endpoints |
| Activation key → org + owner flow | ✅ | `OwnerRegistrationController` + `owner_activation_keys` + `member_invitations` (hashed tokens) |

## Suspected defects / risks (to confirm in Phase 1+)

| # | Item | Severity | Detail |
|---|---|---|---|
| D1 | Membership uniqueness includes `branch_id` | Medium | `uq_membership(user_id, organization_id, branch_id)` — same user can hold TWO memberships in one org on different branches with different roles. `requireMembership` uses filter+first-match → ambiguous role resolution possible |
| D2 | `users.email` as identity helper | Low | Email syncs from Firebase but UID is authoritative — verify no code path authorizes by email |
| D3 | Role-change authorization | Verify | `/api/admin/memberships/{id}/role` + `/api/admin/users/{id}` — confirm only owner/admin can change roles and can't escalate self |
| D4 | Membership `status` lifecycle | Verify | pending→active flow on invite redeem; expired memberships vs subscription gate interaction |
| D5 | Platform admin list is env-var only | Info | Adding platform admins requires Render env change + redeploy — document as operational constraint |

## Phase 0 conclusion

Architecture matches the critical identity design. No blocking defects found in discovery.
Next: Phase 1 defect confirmation (D1–D4) with targeted tests, then hardening plan.
