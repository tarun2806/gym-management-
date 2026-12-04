# Phase 6 Report — Reliability, Security, Performance & Production Readiness

## 1. Executive summary

Phase 6 closed the three highest-risk carry-overs from Phases 4–5 and added
the foundation for subscription history and org timezones:

- **Payment idempotency** — `POST /api/payments` now accepts an
  `Idempotency-Key` header / `idempotency_key` field; replays return the
  stored payment, payload mismatches return 409, and a unique DB index makes
  concurrent duplicates impossible.
- **Last-owner race fixed** — all owner-removal paths now take a
  `PESSIMISTIC_WRITE` lock on the organization row before counting owners;
  ownership transfer locks the same row, serializing the two operations.
- **Subscription history** — new `member_subscriptions` table + entity,
  backfilled from existing member plan fields; plan changes cancel the prior
  active subscription and append a new priced-at-purchase row.
- **Org timezone** — `organizations.timezone` (IANA, default
  `Asia/Kolkata`), validated on create/update, used for attendance day
  boundaries, check-in/out timestamps, and dashboard daily totals.

Workstreams E (staff-invite UI), H (perf tuning), I (observability), J
(backups) were audited and are documented below; the staff-invite UI is the
main deferred item — API is complete and copy-link flow works.

## 2. Previous-phase carry-overs — status

| Item | Status |
|---|---|
| P5-5 payment idempotency | **FIXED** (this phase) |
| P5-6 subscription history | **FIXED** (normalized entity + backfill) |
| P5-7 server-timezone attendance | **FIXED** (org timezone) |
| P4 last-owner concurrency race | **FIXED** (row lock) |
| P4 SMTP unconfigured | Unchanged — `email_sent=false` truthful; copy-link works |
| P4 staff-invite UI | **DEFERRED** — API ready; UI not built (see §8) |
| Playwright after Phase 4/5 | Run — see §17 |

## 3–4. Payment idempotency (Workstream A)

- `payments.idempotency_key` VARCHAR(64) + `request_hash` VARCHAR(64);
  unique index `uk_payments_org_idem (organization_id, idempotency_key)`
  (MySQL treats NULLs as distinct — non-idempotent legacy rows unaffected).
- Replay rules: same key + same payload hash → return stored payment;
  same key + different payload → **409**; concurrent inserts → loser catches
  `DataIntegrityViolationException` and returns the winner's row.
- Razorpay path unchanged: checkout signature verified before trusting
  payload, webhook HMAC-verified on raw body, `razorpay_payment_id` lookup
  makes duplicate callbacks idempotent.

## 5. Subscription history (Workstream B)

- New `member_subscriptions` table (V11): org, branch, member, plan snapshot
  (`plan_id`, `plan_name`, `price`, `currency`), status
  (`active|expired|cancelled|suspended|upcoming`), start/end dates,
  `payment_id`, `created_by`, `created_at`.
- **Backfill**: one row per member with `plan_id`, status derived from
  `expiry_date` vs `CURDATE()`.
- `Member.planId/planName/startDate/expiryDate` remain the live pointer —
  dashboards, portal and existing APIs unchanged (compatibility layer).
- Member create with `plan_id` records a subscription; member update with
  `plan_id` cancels the previous active subscription and appends a new one
  with the plan's current price/currency snapshot.
- New read endpoint: `GET /api/members/subscriptions?member_id=` —
  back-office roles, org + branch scoped.

## 6. Organization timezone (Workstream C)

- `organizations.timezone` VARCHAR(64) NOT NULL DEFAULT 'Asia/Kolkata'.
- `PUT /api/organizations/{orgId}` and `POST /api/organizations` accept
  `timezone`; invalid IANA ids → 400.
- `OrgContextService.orgZone(orgId)` resolves the zone (fallback
  Asia/Kolkata on missing/invalid).
- Attendance check-in/out timestamps and the "already checked in today"
  guard, daily attendance list default, and dashboard `attendance_today` /
  expiry windows now use the org-local date. Timestamps remain
  `LocalDateTime` in org-local time — consistent within the app; a future
  migration to UTC instants is documented as a recommendation.

## 7. Last-owner concurrency (Workstream D)

- `OrganizationRepository.findByIdForUpdate` — `PESSIMISTIC_WRITE` row lock.
- Called at the top of `assertNotLastActiveOwner` (covers setRole,
  setStatus, deactivate, delete, upsert paths) and `transferOwnership`,
  and at the start of `POST /api/organizations/{orgId}/leave`.
- Effect: all owner-count checks for an org serialize on one row — two
  concurrent removals cannot both observe "another owner exists"; transfer
  cannot interleave with a removal mid-flight. All paths are `@Transactional`.

## 8. Staff invitation UI & SMTP (Workstream E)

- **Deferred**: the dedicated staff/trainer/branch-manager invite form was
  not built this phase (budget allocated to A–D + tests). The API is fully
  functional (`POST /api/member-invitations` with `invite_role`,
  `invite_email`, resend, revoke, copy-link response with truthful
  `email_sent`). Copy-link invitations work today via the existing member
  invite UI + `?token=` login prefill.
- SMTP env vars required (unchanged): `SPRING_MAIL_HOST`, `SPRING_MAIL_PORT`,
  `SPRING_MAIL_USERNAME`, `SPRING_MAIL_PASSWORD`, `GYMPRO_MAIL_FROM`.
  Until set, `email_sent=false` is returned and the UI shows copy-link.

## 9. Security audit findings (Workstream G)

| Area | Result |
|---|---|
| Firebase token validation | Verified Phase 0 — signature/expiry enforced by Admin SDK |
| Platform/org separation | Verified — `platform_admin` flag + env allow-list only |
| Tenant isolation | Verified — every audited endpoint filters `organizationId`; IDOR tests in `ControllerBranchIsolationTest` |
| Branch restrictions | Verified — pinned scopes, `resolveBranchId`/`canSeeBranch` |
| Role escalation | Verified — Phase 3 guards + Phase 4 last-owner protection now lock-backed |
| Invitations | Hash-only tokens, single-use, expiry, no raw tokens in logs |
| Payments | Signature-verified gateway; idempotent offline creates; whitelisted statuses/methods |
| Rate limiting | `RateLimitFilter` present (in-memory, per-instance — documented) |
| CORS | Env-driven allow-list (`app.cors.allowed-origins`) |
| Security headers | Spring Security defaults active (nosniff, frame deny, HSTS on TLS) |
| Sensitive logging | Tokens/secrets not logged; invitation raw tokens never logged (Phase 4) |

No new vulnerabilities found in Phase 6 changes.

## 10. Tenant-isolation verification

All new code paths enforce org scope: subscription rows carry
`organization_id` + branch filtering on read; payment idempotency is keyed
per-org (same key in two orgs is independent); timezone is per-org.

## 11. Performance (Workstream H)

Evidence-based changes only:
- New indexes in V11: `member_subscriptions` org/member/(org,status,end_date)
  keys; unique payment idempotency index doubles as lookup index.
- No N+1 introduced: subscription recording is one insert per plan change;
  dashboard adds two indexed count/list queries per request (same pattern
  as existing aggregates).
- No speculative caching/Redis — none justified by measurements.

## 12. Observability (Workstream I)

- `/api/health` returns `{"status":"ok"}` — liveness only, no infra detail
  leaked; Render health check compatible.
- Logging: no secrets/tokens/raw invite tokens logged (verified Phase 4);
  payment idempotency conflicts return generic 409 without payload echo.
- Error handling: `ResponseStatusException` → consistent status codes;
  no stack traces to clients.

## 13. Backup & recovery (Workstream J)

- **TiDB Cloud**: automated backups are a TiDB Cloud platform feature —
  PITR availability depends on the cluster's plan; **not verified from the
  repo**. Manual action: confirm backup schedule/PITR in TiDB Cloud console.
- Flyway migrations are forward-only; V11 is additive (new table + nullable
  columns + backfill INSERT) — rollback = drop `member_subscriptions`, drop
  added columns/indexes; no existing data modified.
- Recommendation: take a manual TiDB snapshot before applying V11 to prod.

## 14. Database migrations

**V11** (`V11__phase6_reliability.sql`):
- `payments` +`idempotency_key`, +`request_hash`; unique index
  `uk_payments_org_idem`.
- `organizations` +`timezone` NOT NULL DEFAULT 'Asia/Kolkata'.
- New `member_subscriptions` table + indexes.
- Backfill INSERT from `members` (plan holders only).

Applied and validated on `gympro_it`: Flyway "Successfully validated 11
migrations", Hibernate `ddl-auto=validate` clean.

## 15. Files changed

**Backend**
- `model/Payment.java`, `model/Organization.java`, `model/MemberSubscription.java` (new)
- `repository/PaymentRepository.java`, `repository/OrganizationRepository.java`,
  `repository/MemberSubscriptionRepository.java` (new)
- `payments/PaymentController.java` — idempotency
- `admin/AdminController.java` — org-row lock, new ctor dep
- `org/OrgController.java` — leave lock, timezone validation
- `auth/OrgContextService.java` — `orgZone()`
- `attendance/AttendanceController.java`, `dashboard/DashboardController.java` — org-local dates
- `members/MemberController.java` — subscription recording + list endpoint
- `db/migration/V11__phase6_reliability.sql`
- Tests: `Phase6ReliabilityTest.java` (new, 6), ctor updates in
  `Phase5OperationsTest`, `AdminRoleEscalationTest`, `OrgLeaveTest`(no change needed),
  `MemberControllerAuthzTest`, `ControllerBranchIsolationTest`

**Frontend**: none this phase.

## 16. API changes

- `POST /api/payments` — optional `Idempotency-Key` header /
  `idempotency_key` body field; 409 on key/payload mismatch; replays return
  existing payment.
- `GET /api/members/subscriptions` — new, org+branch scoped.
- `POST/PUT /api/organizations` — accept/validate `timezone`.
- `POST /api/attendance/check-in|check-out`, `GET /api/attendance`,
  `GET /api/dashboard` — now org-timezone aware (response shape unchanged).

## 17. Test commands & results

```
cd backend && mvn clean test   → Tests run: 157, Failures: 0, Errors: 0
cd frontend && npx vitest run  → 113/113 passed
npx playwright test            → 39 passed, 0 failed, 28 skipped
                                 (skipped = Firebase-auth-gated + screenshot
                                 specs requiring credentials; unchanged)
```

New `Phase6ReliabilityTest` (6): idempotent replay, key/payload conflict,
subscription recorded with price snapshot, plan change cancels previous,
invalid timezone 400, orgZone fallback + override.

English-UI markers (`translate="no"`, `notranslate`, `lang="en"`) preserved —
verified in Phase-6 build output; no frontend changes this phase.

## 18. Skipped tests

28 Playwright specs skip because they need live Firebase credentials /
production-like env — same as every prior run; not counted as passed.

## 19. Remaining risks

- Staff-invite UI absent (API-ready) — product gap, not a defect.
- `LocalDateTime` storage is org-local, not UTC — DST-safe per org but a
  future UTC-instant migration is recommended.
- Payment idempotency hash is strict string equality — `500` vs `"500.0"`
  counts as different payloads (409); clients should send canonical values.
- TiDB backup/PITR unverified — see §13.
- SMTP still unconfigured — copy-link only.

## 20. Manual configuration required

- Confirm TiDB Cloud backup/PITR before prod V11.
- Optional: set org `timezone` per gym (defaults Asia/Kolkata).
- SMTP vars when email delivery is wanted.
- Clients may send `Idempotency-Key` on payment creation (optional but
  recommended for retry safety).

## 21. Staging verification checklist

1. Deploy backend → confirm Flyway V11 applies, `/api/health` ok.
2. Record payment twice with same `Idempotency-Key` → one row.
3. Same key, different amount → 409.
4. Create member with plan → `GET /api/members/subscriptions` shows row
   with price snapshot; change plan → old row `cancelled`, new row active.
5. Set org timezone `America/New_York` → attendance "today" follows NY date.
6. Concurrent owner-removal attempt → second request 409.
7. Playwright smoke on staging.

## 22. Production-readiness verdict

**Conditionally ready for staging.** Critical financial and ownership races
are closed with DB-backed guarantees; subscription history and timezone
foundations are in place. Before production: verify TiDB backups, deploy
V11, configure SMTP if email invites are required, and build the
staff-invite UI. No commits, pushes, merges or deploys performed.
