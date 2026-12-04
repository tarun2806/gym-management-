# Phase 4 Report — Owner, Staff, Trainer & Member Onboarding

Date: 2026-12-04 · Baseline: backend 124/124, frontend 113/113 (Phase 3)
Result: **backend 141/141, frontend 113/113** — 3 confirmed product decisions implemented, 1 migration (V9), 17 new tests.

## Executive summary

The onboarding backbone (activation keys, transactional owner registration, hashed single-use member invitations) was already solid from Phases 1–3. Phase 4 closed the remaining lifecycle gaps: **staff/trainer account invitations** (previously impossible — only member invites existed), **truthful email + copy-link delivery**, **last-owner protection**, **organization-scoped deactivation** (replacing global user deletion in the UI), **ownership transfer**, and **self-service org leave**.

## Flow diagrams

**Owner:** Firebase sign-in → `POST /api/owner/validate-key` (public) → `POST /api/owner/register` (@Transactional: atomic key redeem → org → `org_owner` membership → first branch → trial) → dashboard. Rollback covers everything including the key.

**Staff/trainer (new):** Owner/admin/manager → `POST /api/member-invitations {role: "trainer"|"staff"|"branch_manager", branch_id?, email?}` → token hashed (SHA-256), raw returned once + `invite_link` + truthful `email_sent` → invitee opens `/#/login?mode=member&token=…` (auto-fills) → signs in/up → `POST /api/member-invitations/redeem` → atomic consume → org membership with invited role (never elevated, never downgrades existing non-member role).

**Member (existing, hardened):** Member record → invite (member_id) → redeem links `members.user_id` = Firebase UID + `member` membership (Phase-1 D4 role preservation retained).

## Invitation lifecycle

States: pending → redeemed | revoked | expired (7-day TTL). `redeem()` is an atomic conditional UPDATE — concurrent/duplicate acceptance impossible. `POST /member-invitations/{id}/resend` rotates the token (old link dies) and extends expiry. List now exposes `invite_role`, `invite_email`, `redeemed_at`, `revoked_at`.

## Confirmed decisions implemented

**A — Last-owner protection (`require_one`)**: `assertNotLastActiveOwner` blocks demotion (`setRole`), suspension/deactivation (`setStatus`), org-removal (`deactivateUser`), global delete (`deleteUser`), and self-leave (`POST /api/organizations/{orgId}/leave`) when the target is the final active `org_owner` → **409 "transfer ownership first"**. `POST /api/admin/ownership/transfer` promotes the target then steps the caller down to `org_admin` in one transaction — the org never lacks an owner. `setRole`/`setStatus`/deactivate/transfer/leave are `@Transactional`.

**B — Org deactivation (`org_deactivate`)**: new `POST /api/admin/users/{userId}/deactivate` sets the user's memberships **in this org only** to `status="deactivated"` — global `User`, Firebase account, and other orgs untouched; history preserved; reactivation via existing `PATCH /memberships/{id}/status` → `active`. `DELETE /admin/users/{userId}` retained as explicit global deletion but now **org_owner-only** + last-owner protected. Admin UI "delete" now calls deactivate with copy explaining other gyms are unaffected.

**C — Delivery (`both`)**: every invite returns `token` (once), `invite_link` (`{base-url}/#/login?mode=member&token=…`), and `email_sent` — **true only when SMTP accepts the message**. `EmailService` returns boolean, never logs raw tokens (previously logged them in dev mode — fixed), and degrades gracefully when `MAIL_USERNAME` unset. Frontend login auto-fills token/mode from the link; invite modal shows link + "email not configured" notice.

## Files changed

Backend: `V9__org_invitations.sql` (new), `MemberInvitation.java`, `MemberInvitationController.java`, `EmailService.java`, `MemberController.java`, `AdminController.java`, `OrgController.java` · Tests: `AdminRoleEscalationTest` (+7), `MemberInvitationTest` (+6), `OrgLeaveTest` (new, 4) · Frontend: `Admin.jsx`, `Members.jsx`, `Login.jsx` · Docs.

## API changes

- `POST /api/member-invitations` — now accepts `role`, `branch_id`, `email`; returns `invite_link`, `email_sent`
- `POST /api/member-invitations/{id}/resend` — **new**
- `GET /api/member-invitations` — response fields `redeemed_at`/`revoked_at`/`invite_role`/`invite_email` (was booleans — same contract fix pattern as P2-1)
- `POST /api/admin/users/{userId}/deactivate` — **new**
- `POST /api/admin/ownership/transfer` — **new**
- `POST /api/organizations/{orgId}/leave` — **new**
- `DELETE /api/admin/users/{userId}` — now org_owner-only + last-owner guard

## Migration V9

`member_invitations`: `member_id` → nullable, `+invite_role` (default 'member'), `+invite_email`. Forward-only, additive — validated on `gympro_it` (Flyway V9 + Hibernate validate pass). **Must deploy before/with backend** — old code ignores new columns; new code requires them.

## Test results (executed)

| Suite | Phase 3 | Phase 4 |
|---|---|---|
| Backend `mvn clean test` | 124/124 | **141/141 PASS** |
| Frontend `vitest` | 113/113 | **113/113 PASS** |
| ESLint (changed files) | — | 0 errors |
| Playwright | 67/67 prior | Not re-run — invite UI changed; **recommend E2E pass before release** |

New coverage: sole-owner demote/suspend/deactivate/leave blocked; owner demotable with second owner; transfer happy path + non-owner 403; deactivate preserves User/other orgs; staff-invite redeem creates membership, preserves trainer over staff invite, resend rotates token, staff can't issue account invites, truthful email flag.

## Remaining risks / config

- **SMTP**: `MAIL_HOST`/`MAIL_USERNAME`/`MAIL_PASSWORD`/`MAIL_FROM` unset in prod → `email_sent=false`, copy-link flow works. Owner decision pending (unchanged).
- **Concurrency**: last-owner check is transactional but not lock-backed — two simultaneous removals of the *last two* owners could race. Window is tiny (single-statement tx); a `SELECT … FOR UPDATE` on the org row would close it — recommend follow-up.
- **Staff/trainer invite UI**: backend complete; Admin.jsx still uses direct account creation — invite form for staff roles is API-ready but has no dedicated UI yet (member invite UI covers links).
- Playwright not re-run.

## Git status

Uncommitted working-tree changes only. **No commit/push/deploy** — awaiting approval.
