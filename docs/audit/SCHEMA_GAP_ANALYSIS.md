# Round 5 — Schema Gap Analysis

Date: 2026-12-04 · Auditor: Devin

## Verdict: no new tables required

Every Firestore-observed data type and every application feature already has a MySQL destination. V1–V11 cover all 32 entities; `ddl-auto=validate` passes in tests.

## Field-level mapping (Firestore → MySQL)

| Firestore | MySQL | Notes |
|---|---|---|
| `users/{uid}` email/username | `users.email/username` | `role` intentionally absent — roles = `organization_memberships.role` |
| `settings/gym_info` (gymName,address,capacity,openTime,closeTime,website) | `settings` row key `{orgId}:gym_info`, JSON value | same keys usable verbatim |
| `settings/app_preferences` (currency,dateFormat,language) | `settings` key `{orgId}:app_preferences` | `currency.js` already reads `/api/settings/app_preferences` |
| `membership_plans` (name,price,duration,features,status) | `membership_plans` | adds org_id, branch linkage via members, billing_type, description |

## Gaps found

| # | Gap | Severity | Resolution |
|---|---|---|---|
| G1 | `DELETE /api/membership-plans/{id}` hard-deleted rows referenced by `members.plan_id` / `member_subscriptions.plan_id` FKs → 500 on delete-in-use | Medium | **Fixed** — now returns 409 CONFLICT; deactivate via `PUT {status:"inactive"}` instead |
| G2 | No `GET /api/membership-plans/{id}` detail endpoint | Low | Not implemented — list endpoint covers UI needs; documented |
| G3 | Firestore data not yet in MySQL (settings, 3 plans) | High (data, not schema) | Migration plan below — owner action |
| G4 | `gympro` DB has 0 orgs/memberships — onboarding not run | Info | By-design activation-key flow |

## Constraints verified
- Money: `DECIMAL(12,2)`/`precision=12,scale=2` everywhere — no floats.
- Tenant: every business table has `organization_id`; branch-scoped tables add `branch_id`.
- FKs present: `members.plan_id → membership_plans`, org FKs throughout.
- No plaintext passwords (`password_hash` only, `@JsonIgnore` on serialization).
- Unique constraints: users.email, membership id `userId:orgId`, payment idempotency keys.
