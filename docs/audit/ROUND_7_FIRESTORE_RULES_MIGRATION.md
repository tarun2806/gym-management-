# Round 7 — Firestore Production Rules Migration

Date: 2026-12-05 · Scope: local `firestore.rules` hardening + emulator verification. **No deployment, no production changes, no commits.**

## 1. Live vs local rules comparison

| Aspect | Live production (published 2025-12-20, confirmed via Console) | Local `firestore.rules` |
|---|---|---|
| `members`, `attendance`, `classes`, `class_bookings`, `trainers`, `equipment`, `membership_plans`, `payments`, `workout_plans`, `diet_plans`, `settings` | Read/write allowed for staff & manager roles | `allow read, write: if false` — fully denied |
| `organizations`, `organization_memberships`, `branches` | Not present / unmanaged | Org-membership-scoped rules (see §3) |
| `users/{uid}` | Legacy role field trusted | Self-read/update only; role immutable, only `username`/`email` editable |
| `system_logs` | Legacy | Append-only for verified users; org-scoped reads for managers |
| Unknown collections | Default Firestore behavior | Catch-all `allow read, write: if false` |

The application uses **zero** client Firestore business-data access (verified Round 5: only `getAuth` is imported). Deploying the local rules cannot break any frontend feature; server-side Admin SDK access (token verification, migration importer) bypasses rules entirely.

## 2. Vulnerabilities identified in local rules (pre-fix)

| # | Severity | Issue |
|---|---|---|
| V1 | Functional bug | `branches` delete used `request.resource.data.org_id` — `request.resource` does not exist on delete → rule always errored (fail-closed but broken). |
| V2 | Security | `organization_memberships` delete used `request.resource.data.org_id` — same null-resource bug; owner deletes always denied. |
| V3 | Security | `isOrgMember`/`isOrgOwner` ignored membership `status` — suspended/inactive members retained full org access. |
| V4 | Security | Membership create/update did not constrain `role` — an org owner could write `role: "platform_admin"` into a membership doc, and could rewrite `user_id`/`org_id` identity fields on update. |
| V5 | Security | Branch `manager_id` alone granted update rights — a user named as manager on a branch doc could modify it with **no org membership and no email verification**. |
| V6 | Security | `system_logs` create allowed any verified user to inject logs claiming any `org_id` — cross-tenant audit-feed pollution. |

## 3. Changes made to `firestore.rules`

- **Membership status enforcement**: `isOrgMember`/`isOrgOwner` now require `data.get('status','active') == 'active'` (missing status defaults to active for backward compatibility; `isOrgStaff`/`isOrgManager` inherit via `isOrgMember`).
- **`isAssignableMembershipRole()`**: whitelist `['org_owner','org_admin','branch_manager','staff','trainer','member']` — `platform_admin` and legacy roles can never be granted via client writes.
- **Membership create**: requires `user_id == membershipId` (doc ID is the member's Firebase UID) + valid role.
- **Membership update**: authz on `resource.data.org_id` (existing doc), `org_id`/`user_id` pinned immutable, role whitelisted.
- **Membership delete**: fixed to `resource.data.org_id`.
- **Branch delete**: fixed to `resource.data.org_id`.
- **Branch update**: manager path now requires `isOrgMember(resource.data.org_id)` (active membership + verified email); `org_id` and `manager_id` remain pinned for all non-platform-admin writers.
- **system_logs create**: if `org_id` present it must be an org the caller actively belongs to.
- Fail-closed preserved: every helper requires `signedIn()` + verified email (or platform-admin/owner bypass) + `exists()` before `get()`; catch-all denies everything unmatched.

## 4. Test results

`npm run test:rules` (Firestore emulator): **165/165 pass** (was 149; +16 new regression tests).

New tests cover: owner role update allowed, org_id/user_id immutability, `platform_admin` grant denied, doc-ID/user_id mismatch denied, owner membership delete allowed, member delete denied, suspended/inactive membership loses access, manager cannot reassign `manager_id` or move org, manager-without-membership denied, branch delete own-org allowed / cross-org denied, cross-org log injection denied, own-org log append allowed.

## 5. Deployment readiness

✅ Rules compile and pass all emulator tests. ✅ No frontend dependency on denied collections. ✅ Admin SDK unaffected. ⏳ **NOT deployed** — live rules remain the legacy permissive set until the owner runs the deploy command.

## 6. Production deployment command (requires owner approval + `firebase login`)

```bash
cd "/Users/pc/Documents/My Projects/gym-management-"
firebase deploy --only firestore:rules --project gym-management-1d3a8
```

Post-deploy verification: re-run `npm run test:rules` is local-only; for live verification, attempt a client read of `members` from an authenticated browser session — must be denied.

## 7. Rollback

- **Console**: Firebase Console → Firestore → Rules → Release history → restore the 2025-12-20 release (one click).
- **CLI**: `git show <previous-sha>:firestore.rules > firestore.rules && firebase deploy --only firestore:rules --project gym-management-1d3a8`
- Risk of rollback: only re-opens client access to legacy collections — no data loss either direction.

## 8. Status

**Production is NOT secure until these rules are deployed and verified.** All local work is complete and tested; the only remaining step is the owner-authorized deploy.
