# GymPro Role–Permission Matrix (backend-enforced)

Authoritative source: `OrgContextService` role sets + per-controller `require*` calls. Frontend visibility mirrors this but is **not** a security boundary. Org-scoped unless noted; branch-scoped memberships see only their branch (`readBranchScope`/`canSeeBranch`).

Role sets: `BACKOFFICE` = owner,admin,bm,staff,trainer · `OPS` = owner,admin,bm,staff · `FINANCE` = owner,admin · `PLAN` = owner,admin,bm,trainer · `SETTINGS`/`PLAN_ADMIN` = owner,admin,bm.

| Feature | platform_admin | org_owner | org_admin | branch_manager | trainer | staff | member |
|---|---|---|---|---|---|---|---|
| Platform admin (`/api/platform/*`) | ✅ all orgs | — | — | — | — | — | — |
| Org management (`/api/organizations`) | create/suspend | owner/admin ops | owner/admin ops | — | — | — | member self |
| Org settings (`/api/settings`) | ✅ | ✅ | ✅ write | read | — | — | — |
| Branch management | ✅ | ✅ | ✅ | own branch | — | — | — |
| Members CRUD (`/api/members`) | ✅ | ✅ | ✅ | branch | — | ✅ branch | self via `/api/me` |
| Member invitations | ✅ | ✅ | ✅ | ✅ | — | ✅ | redeem own |
| Trainers (`/api/trainers`) | ✅ | ✅ | ✅ | branch | — | ✅ branch | — |
| Membership plans (`/api/membership-plans`) | ✅ | ✅ | ✅ | ✅ (PLAN_ADMIN) | view | — | view active |
| Subscriptions/billing | ✅ | ✅ | — | — | — | — | own `/api/me/subscription` |
| Payments/invoices/expenses/payroll (`FINANCE`) | ✅ | ✅ | ✅ | record-only endpoints | — | — | own invoices |
| Attendance | ✅ | ✅ | ✅ | branch | ✅ | ✅ branch | self |
| Classes/bookings | ✅ | ✅ | ✅ | ✅ | ✅ | view | book self |
| Equipment/inventory/products | ✅ | ✅ | ✅ | ✅ | — | ✅ branch | — |
| Workout/diet plans (`PLAN`) | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | view own |
| PT packages/sessions | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | — |
| Dashboard/reports | ✅ | ✅ | ✅ | branch | ✅ | branch | own portal |
| Notifications | own | own | own | own | own | own | own |
| Audit logs (`system_logs`) | ✅ | org managers | org managers | org managers | — | — | append own |
| Owner activation (`/api/owner/register`) | — | key-gated | — | — | — | — | — |

Key enforcement: membership `status=="active"` required; org suspension + subscription entitlement gate (`checkOrgStanding`) on back-office roles; `platform_admin` is a DB flag on `users`, env-bootstrapped, never client-assignable.
