# Round 8 — Post-Deployment Firestore Verification

Date: 2026-12-05 · Scope: read-only verification that production Firestore rules match the reviewed local rules. No deploys, no production data changes, no commits.

## Verification method

Live rules were fetched directly from the Firebase Rules API (`firebaserules.googleapis.com` → `releases/cloud.firestore` → ruleset source) using the authenticated Firebase CLI session, and compared byte-for-byte with local `firestore.rules`.

**Result: `LIVE == LOCAL` — identical (7,524 bytes each).** The release the user deployed at ~10:48 AM is exactly the Round 7-reviewed ruleset.

## Check results

| # | Check | Status | Evidence |
|---|-------|--------|----------|
| 1 | Deployed rules match reviewed local rules | ✅ PASS | Rules API fetch: byte-identical to `firestore.rules` @ working tree (Round 7 version). |
| 2 | All emulator tests pass | ✅ PASS | `npm run test:rules` re-run post-deploy: **165/165** (28s). |
| 3 | Legacy business collections deny client access | ✅ PASS | Live rules contain `allow read, write: if false` for members, attendance, classes, class_bookings, trainers, equipment, membership_plans, payments, workout_plans, diet_plans, settings; covered by 44 emulator assertions across all roles + unauthenticated. |
| 4 | Org members have only intended permissions | ✅ PASS | Org read scoped to `isOrgMember`; org update/delete owner-or-platform-admin only; branch manager updates pinned to own org + unchanged `org_id`/`manager_id`. |
| 5 | Suspended/inactive members denied | ✅ PASS | `status == 'active'` enforced in `isOrgMember`/`isOrgOwner`; regression tests assert suspended member loses org/branch read and inactive owner loses update. |
| 6 | Org/branch isolation enforced | ✅ PASS | Cross-org read/write denied in tests (owner A ↔ org B branches/orgs/memberships/logs). |
| 7 | Owners cannot grant platform_admin | ✅ PASS | `isAssignableMembershipRole` whitelist excludes `platform_admin`; test asserts create with that role fails. |
| 8 | Delete rules use `resource.data` correctly | ✅ PASS | Membership + branch deletes evaluate `resource.data.org_id`; positive tests confirm owner same-org delete succeeds, cross-org fails. |
| 9 | Firebase Admin SDK unaffected | ✅ PASS | Admin SDK bypasses security rules entirely; backend `FirebaseAuthProvider.verifyIdToken()` path untouched (backend healthy on :8090). |
| 10 | Catch-all denies unknown collections | ✅ PASS | `match /{document=**} → if false`; emulator test asserts read/write denied. |

## Residual notes

- Emulator tests prove rule *logic*; they cannot exercise production data. No production documents were read or modified.
- `callerRole()` reads `users/{uid}.role` — clients cannot escalate it (create forces `role == 'member'`; update pins `role` and limits diff to `username`/`email`). Platform admin provisioning remains server-side only.
- Deploy warnings observed (non-blocking): unused function `isOrgStaff`, invalid variable name `request` at 55:26 — cosmetic lint warnings in the rules compiler; rules compiled and released successfully.
- Git state: `firestore.rules`, `firestore-tests/rules.test.js`, and audit docs remain **uncommitted** per restrictions.

## Verdict

**PASS — Firestore rules migration verified.** Live production rules are byte-identical to the reviewed, tested local ruleset. This closes the last UNVERIFIED item from Round 6. Remaining unverified console items from earlier rounds: Firebase Auth authorized domains and GCP API-key restrictions (console-only checks).
