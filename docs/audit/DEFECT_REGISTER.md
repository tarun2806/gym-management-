# Defect Register — Phase 1 (updated)

| ID | Severity | Status | Description | Resolution |
|---|---|---|---|---|
| D1 | Medium | **FIXED** | Same user could hold multiple active memberships in one org (unique key includes `branch_id`); `requireMembership` used `findFirst()` → nondeterministic role/branch resolution | `OrgContextService.requireMembership` now resolves deterministically: X-Branch-Id header match → org-wide (null branch) → role rank → branch id |
| D2 | Low | **VERIFIED SAFE** | Email-vs-UID identity: `FirebaseTokenFilter`/`MeController` authenticate by Firebase UID; email is display/lookup only, never an authz key | No defect — documented in Phase 1 report |
| D3 | Medium | **FIXED** | `AdminController.setRole` checked elevation of the *new* role only; an `org_admin` could demote an `org_owner`/`org_admin` to a lower role | Current-role protection added: caller must outrank target's existing role (or be org_owner/platform_admin) |
| D4 | Medium | **FIXED** | `MemberInvitationController.redeem` unconditionally set `role="member"` on an existing membership → could silently downgrade trainer/staff | Redeem now only fills a missing/blank/member role; existing higher-privilege roles preserved |
| D5 | Info | DOCUMENTED | Platform admin changes require env var + redeploy | `FirebaseTokenFilter` — unchanged |
| D6 | Info | DOCUMENTED | In-memory rate limiting per-instance | `RateLimitFilter` — unchanged |
| D7 | Info | DOCUMENTED | Prod subscription plans empty; Razorpay/SMTP dormant | Owner decisions pending — unchanged |
| P2-1 | Medium | **FIXED (Phase 2)** | `GET /api/platform/activation-keys` returned `redeemed`/`revoked` booleans but `ActivationKeys.jsx` read `redeemed_at`/`revoked_at` → every key displayed "Active", redeemed dates/actors never shown, Revoke button rendered on redeemed keys | `PlatformAdminController.listKeys` now returns `redeemed_at`/`revoked_at`/`redeemed_by`; frontend shows redeeming user |
| P3-1 | High | **FIXED (Phase 3)** | `AdminController.addMember` JPA-merge overwrote existing `userId:orgId` memberships → org_admin could demote org_owner bypassing D3; client `branch_id` unvalidated | 409 on existing membership; `resolveBranchId` validates branch |
| P3-2 | High | **FIXED (Phase 3)** | `AdminController.setStatus` let org_admin suspend the org_owner's membership → lockout | `assertCanModifyElevated` — elevated targets owner-only |
| P3-3 | High | **FIXED (Phase 3)** | `setUserStatus`/`deleteUser`/`upsertUser` let org_admin suspend/delete owner's global User row (cross-org impact) | `assertCanManageUser` — elevated-membership targets owner-only |
| P3-4 | Medium | **FIXED (Phase 3)** | `GET /admin/logs` returned top-50 logs across ALL orgs — cross-tenant audit leak | `findTop50ByOrgIdOrderByCreatedAtDesc(orgId)` |
| P4-1 | High | **FIXED (Phase 4)** | No last-owner protection — final `org_owner` could be demoted/suspended/removed | `assertNotLastActiveOwner` on setRole/setStatus/deactivate/delete/leave → 409; `POST /admin/ownership/transfer` |
| P4-2 | High | **FIXED (Phase 4)** | `DELETE /admin/users/{id}` deleted the global User + all org memberships — org removal destroyed cross-gym identity | New `POST /admin/users/{id}/deactivate` (org-scoped, status `deactivated`); DELETE retained owner-only for explicit global deletion |
| P4-3 | Medium | **FIXED (Phase 4)** | No staff/trainer invitation flow; `EmailService` logged raw tokens and swallowed failures silently; invite response lacked link/truthful email status | V9 migration + `invite_role`/`invite_email`; resend endpoint; `email_sent` boolean; `invite_link`; token-free logs |
| P4-4 | Low | **FIXED (Phase 4)** | No self-service org leave; no ownership-transfer endpoint | `POST /api/organizations/{orgId}/leave` (status `left`, last-owner guarded); `POST /api/admin/ownership/transfer` |

Tests added: 5 backend regression tests (2× D1 in `OrgContextServiceTest`, 2× D3 in `AdminRoleEscalationTest`, 1× D4 in `MemberInvitationTest`). Backend suite now 113/113.

Phase 2 added 5 tests in `PlatformAdminAccessTest` (vendor authz, key lifecycle contract). Backend suite now 118/118.

## Phase 5 additions

| ID | Severity | Status | Description | Resolution |
|---|---|---|---|---|
| P5-1 | Medium | **FIXED (Phase 5)** | `POST /api/payments` stored client-supplied `status` verbatim (any string) and never validated `member_id` against the org | Status whitelist (`completed/pending/failed/refunded`) + member↔org check (400); covered by `Phase5OperationsTest` |
| P5-2 | Medium | **FIXED (Phase 5)** | No payment-method/transaction-ref/actor fields on `Payment`; UI couldn't record UPI refs | V10 columns `payment_method`/`transaction_ref`/`recorded_by`; method whitelist; Payments.jsx form updated |
| P5-3 | Medium | **FIXED (Phase 5)** | `AttendanceController.checkIn` did not verify member status — inactive members could check in | 409 unless member `status == "Active"`; test added |
| P5-4 | Low | **FIXED (Phase 5)** | `MembershipPlan` lacked description/currency/billing-type; dashboard lacked expiry/pending-payment aggregates | V10 columns + entity/controller fields; `expired_members`, `expiring_soon`, `pending_payments` in `/api/dashboard` |
| P5-5 | Low | **OPEN** | Payment creation has no idempotency key — retried requests can double-record | Documented; recommend client UUID + unique index before online retries |
| P5-6 | Low | **OPEN** | Subscriptions are member fields, not a normalized entity — no multi-plan history or renewal audit trail | Documented; acceptable for current scope |
| P5-7 | Info | **OPEN** | Attendance day boundaries use server timezone; no org timezone setting | Documented limitation |

Tests added: 10 in `Phase5OperationsTest`. Backend suite now 151/151; frontend 113/113.

## Phase 6 additions

| ID | Severity | Status | Description | Resolution |
|---|---|---|---|---|
| P6-1 | High | **FIXED (Phase 6)** | Payment creation had no idempotency — retries could double-record | `idempotency_key`+`request_hash` columns, unique `(org,key)` index, replay/409 semantics, race-safe catch |
| P6-2 | High | **FIXED (Phase 6)** | Last-owner check was not lock-backed — concurrent removals could both pass | `findByIdForUpdate` PESSIMISTIC_WRITE on org row in all owner-mutation paths + transfer + leave |
| P6-3 | Medium | **FIXED (Phase 6)** | No normalized subscription history; renewals overwrote member fields | `member_subscriptions` table/entity/repo, V11 backfill, record-on-plan-change with price snapshot, `GET /api/members/subscriptions` |
| P6-4 | Medium | **FIXED (Phase 6)** | Attendance/dashboard used server timezone | `organizations.timezone` (IANA, default Asia/Kolkata), validated, `orgZone()` used for day boundaries |
| P6-5 | Low | **OPEN** | Staff/trainer invite UI not built (API complete) | Deferred — copy-link flow works via existing invite UI |
| P6-6 | Info | **OPEN** | TiDB Cloud backup/PITR not verified from repo | Manual action in TiDB console before prod migration |
| P6-7 | Info | **OPEN** | Attendance stores org-local `LocalDateTime`, not UTC instants | Documented; future migration recommended |

Tests added: 6 in `Phase6ReliabilityTest`. Backend suite now 157/157; frontend 113/113; Playwright 39 pass / 28 skipped / 0 fail.

## Phase 7 additions

| ID | Severity | Status | Description | Resolution |
|---|---|---|---|---|
| P7-1 | High | **FIXED (Phase 7)** | Staff/trainer/branch-manager invitation API existed but no UI | New "Invites" tab in Admin.jsx: create/resend/revoke/renew, copy-link, truthful email status |
| P7-2 | Medium | **FIXED (Phase 7)** | Plan UI lacked description/currency/billing_type (Phase 5 API fields) | `validatePlan` passthrough + inputs in create/edit modals |
| P7-3 | Medium | **FIXED (Phase 7)** | Payment form didn't send idempotency key (Phase 6 backend unused) | Per-session UUID `idempotency_key` sent on create |
| P7-4 | Low | **OPEN** | Subscription history UI not surfaced (API `GET /api/members/subscriptions` ready) | Deferred — member detail shows current plan/expiry |
| P7-5 | Low | **OPEN** | Org timezone picker absent from Settings UI (API accepts `timezone`) | Deferred |
| P7-6 | Info | **OPEN** | 28 Playwright specs need live Firebase credentials | Documented; not counted as passed |

Tests: backend 157/157 (unchanged), frontend 113/113, ESLint 0 errors, Playwright 39 pass / 0 fail / 28 skipped.

## Phase 8 additions

| ID | Severity | Status | Description | Resolution |
|---|---|---|---|---|
| P8-1 | Medium | **FIXED (Phase 8)** | Subscription history API existed but no UI | Member view modal now lists `GET /api/members/subscriptions` rows (plan, dates, price snapshot, status) |
| P8-2 | Medium | **FIXED (Phase 8)** | Org timezone had no settings UI | Admin → Gym tab timezone select (IANA, default Asia/Kolkata) saved via `PUT /api/organizations/{id}` |
| P8-3 | Low | **FIXED (Phase 8)** | Settings "Language" dropdown offered Hindi/Spanish despite English-only product | Non-English options removed |
| P8-4 | Info | **BLOCKED** | Authenticated Playwright (28 specs), SMTP e2e, Razorpay test-mode e2e, TiDB backup verification | Require owner credentials/console access — see STAGING_ACCEPTANCE_CHECKLIST.md |

Tests: backend 157/157, frontend 113/113, ESLint 0 errors, Playwright 39 pass / 0 fail / 28 skipped (credential-gated).

## Phase 9 additions

| ID | Severity | Status | Description | Resolution |
|---|---|---|---|---|
| P9-1 | Medium | **FIXED (Phase 9)** | `recordSubscription` could insert duplicate active subscription rows on retried member updates | Dedupe guard: skip insert when identical active sub (same plan + end date) exists |
| P9-2 | Medium | **DOCUMENTED (Phase 9)** | Attendance `check_in/check_out` are org-local `LocalDateTime`; historical rows' timezone is unknowable | Safe dual-write migration plan documented in PHASE_9_REPORT §3 — not executed pending approval |
| P9-3 | Info | **OPEN (decision)** | Permission asymmetries (trainer∉OPS, staff∉finance, BM∉finance) | Awaiting product confirmation — matrix in PHASE_3_REPORT |

Backend suite: 157/157 after change. No migrations added. Frontend untouched.

## Phase 10 additions

| ID | Severity | Status | Description | Resolution |
|---|---|---|---|---|
| P10-1 | High (advisory) | **OPEN — needs Firebase upgrade plan** | `websocket-driver@0.7.5` critical DoS advisories via `firebase → @firebase/database → faye-websocket`; database SDK unused by app (only app/auth/firestore imported) | Documented in PHASE_10_REPORT §G; fix requires breaking Firebase major bump — owner decision |
| P10-2 | High (advisory) | **OPEN — needs Firebase upgrade plan** | `@grpc/grpc-js ≤1.13.5` high advisories, transitive via Firebase deps | Same remediation path as P10-1 |
| P10-3 | Info | **VERIFIED CLEAN** | Security audit areas A–H: auth filter, tenant isolation, mass assignment (all Map/DTO bodies), CORS allow-list, rate limits, no secrets/XSS/token storage issues, env-driven config | No code changes required — evidence in PHASE_10_REPORT |

## Phase 11 additions

| ID | Severity | Status | Description | Resolution |
|---|---|---|---|---|
| P11-1 | Critical (advisory) | **FIXED (Phase 11)** | `websocket-driver@0.7.5` critical DoS via faye-websocket | `npm audit fix` (non-breaking) → 0.8.3; Vitest 113/113 re-verified |
| P11-2 | High (advisory) | **OPEN — upstream unpatched** | `@grpc/grpc-js@1.9.16` via `@firebase/firestore` (pins `~1.9.0`; even latest firestore 4.20.0 still pins ~1.9.0). Audit "fix" is firebase@9 downgrade — rejected | Documented; monitor Firebase releases; forcing override risks gRPC API breakage |
| P11-3 | Info | **OPEN — devDep mismatch** | `@firebase/rules-unit-testing@6.0.0` requires `firebase@^13` but app on 12.19.0 → npm marks firebase "invalid" | Bump rules-unit-testing or firebase to 13 in planned upgrade; dev-only, no runtime impact |

## Phase 12 additions

| ID | Severity | Status | Description | Resolution |
|---|---|---|---|---|
| P12-1 | High | **OPEN — upstream unpatched** | `@grpc/grpc-js@1.9.16` advisory persists even on firebase@13.4.0/firestore@4.20.0 (still pins `~1.9.0`) | Firebase 13 upgrade fixes P11-3 mismatch but NOT this; monitor upstream; override only after a production soak period |
| P12-2 | Info | **OPEN — decision** | Firebase 13 upgrade path verified compatible on paper (app uses only app/auth/firestore modular APIs) | Awaiting owner approval gate before implementation |
| P12-3 | — | **VERIFIED** | Final certification (pre-staging-removal): backend 157/157, Vitest 113/113, ESLint 0 errors, build clean, audit=4 high (grpc chain only) | Report deleted with staging removal; superseded by COMPLETE_PROJECT_AUDIT.md |
