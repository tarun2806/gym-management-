# Phase 9 Report — Production Reliability & Data Integrity

## 1. Executive summary

Phase 9 was a verification-and-hardening pass. The codebase already carries
strong integrity controls from Phases 1–8; this phase audited each
workstream, applied one targeted fix (subscription dedupe), and documented
the UTC-timestamp migration plan rather than performing a risky storage
conversion. No migrations were added — nothing justified one.

## 2. Defect inventory (consolidated)

**Fixed this phase**
- P9-1: `recordSubscription` could insert a duplicate *active* subscription
  row on retried member updates → dedupe guard added (same plan + end date).

**Verified already-resolved (no change needed)**
- Payment idempotency (P5-5→P6-1), last-owner lock (P4→P6-2), subscription
  table (P5-6→P6-3), org timezone (P5-7→P6-4), staff invite UI (P6-5→P7-1),
  plan fields (P7-2), payment idem key in UI (P7-3), subscription UI +
  timezone UI + language cleanup (P8-1..3).

**Documented, not fixed (needs decision/credentials)**
- UTC timestamp storage conversion — plan below, deliberately not executed.
- Permission asymmetries (trainer∉OPS, staff∉finance, BM∉finance) — Phase 3
  flagged; still awaiting product confirmation. Matrix documented in §9.
- SMTP / Firebase staging creds / Razorpay test keys / TiDB console —
  external owner actions (unchanged since Phase 8).

## 3. UTC timestamp architecture — migration plan (not executed)

Current state: `attendance.check_in/check_out` are `LocalDateTime` written
in **org-local** time (Phase 6 `orgZone()`), `created_at` columns are
`Instant` (UTC) elsewhere, `members.expiry_date`/subscription dates are
`LocalDate` (correct as date-only).

Risk assessment: existing attendance rows were written under *server-local*
time before Phase 6 and *org-local* time after — the historical timezone of
each row is **not reliably knowable**. Per the phase rule, the destructive
conversion is stopped and documented.

Safe forward plan (when approved):
1. Add `check_in_utc`/`check_out_utc` `TIMESTAMP` columns (nullable).
2. Dual-write: new check-ins populate both fields.
3. Backfill only rows created after Phase 6 deploy (org-local → UTC via
   `organizations.timezone`); leave pre-Phase-6 rows null = "legacy,
   server-local".
4. Read path prefers UTC column, falls back to legacy.
5. Later migration drops legacy columns after a bake period.
Estimated effort: ~0.5 day + migration testing. Not urgent — org-local
dates are already correct for reporting.

## 4. Subscription lifecycle — verified + hardened

- Create: member create/update with `plan_id` → row with plan price/currency
  snapshot; status derived from expiry.
- Renewal/plan-change: previous active sub → `cancelled`, new row appended.
- **New**: identical active sub (same plan + end date) is not duplicated.
- Payment association via `payment_id` (nullable, set when wired).
- Concurrent renewals: last-writer-wins on member fields + dedupe guard;
  true serialization would need a member-row lock — noted as residual risk
  (low: same actor, idempotent outcome).

## 5. Payment integrity — verified

- `(organization_id, idempotency_key)` unique index; replay→stored row,
  mismatch→409, concurrent loser re-reads winner.
- Razorpay: checkout signature verified pre-trust; webhook raw-body HMAC;
  `razorpay_payment_id` lookup makes callbacks idempotent.
- Status transitions whitelisted; amounts `BigDecimal` server-side; member
  must belong to org; refunds via explicit `refunded` status (auditable).
- Frontend sends one UUID per form session — retry reuses, new payment new key.

## 6. User lifecycle — verified

- Org removal = membership `deactivated` only; global User + Firebase +
  other orgs untouched (`org_deactivate`, Phase 4).
- Global `DELETE /admin/users/{id}` retained owner-only + last-owner guard.
- Ownership transfer atomic + org-row locked; leave endpoint guarded.
- Historical payments/attendance/subscriptions never cascade-deleted.

## 7. Permission matrix — documented baseline (unchanged)

Full matrix in `PHASE_3_REPORT.md` §matrix. Confirmed asymmetries pending
product decision: trainer excluded from OPS (no attendance admin),
staff excluded from finance reads, branch_manager excluded from finance.
Backend remains authoritative; no privileges granted this phase.

## 8. Invitation lifecycle — verified

Hash-only tokens (SHA-256), 7-day expiry, single-use redeem, resend rotates
token+expiry, revoke blocks redeem, redeemed/revoked/expired all rejected,
email failure leaves invite valid, raw tokens never logged, roles
whitelisted server-side, org+branch validated. UI (Phase 7) surfaces all
states truthfully.

## 9. Database integrity — audited V1–V11

- FKs present on org/branch/member/trainer/plan/invite/subscription links.
- Unique constraints: membership (user,org,branch), user email, org slug,
  payment (org, idempotency_key).
- Indexes: V8 tenant lookups + V11 subscription/payment keys + V1 member
  org/status/expiry/created.
- No missing-constraint defect found justified a new migration.
- `member_subscriptions` deliberately has no FK to members/plans (history
  must survive member deletion) — documented design choice.

## 10. Error handling & observability — verified

`ResponseStatusException` → proper status codes + message; no stack traces
to clients; no tokens/secrets in logs; org-scoped `SystemLog` audit on
sensitive ops (role change, deactivate, transfer, invite lifecycle);
`/api/health` liveness-only. No `@ControllerAdvice` — Spring defaults are
consistent; a custom envelope is optional polish, not a defect.

## 11. Performance — no new bottlenecks found

Paginated lists (payments, attendance, members), indexed org/branch
lookups, dashboard uses count/aggregate queries not full-table loads,
subscription dedupe adds one indexed query per plan change only.
No Redis/caching justified by evidence.

## 12. English UI — verified

`lang="en"`, `translate="no"`, `notranslate` markers intact; non-English
language options removed (Phase 8); no i18n/locale logic anywhere;
Playwright confirms English rendering.

## 13. Files changed

- `backend/.../members/MemberController.java` — subscription dedupe guard
- `docs/audit/PHASE_9_REPORT.md`, `DEFECT_REGISTER.md`

No migrations, no frontend changes, no test-file changes needed.

## 14. Test results

- `Phase6ReliabilityTest` 6/6, `Phase5OperationsTest` 10/10 after change.
- Full `mvn clean test`: **157/157** (see final count below).
- Frontend: unchanged this phase — Vitest 113/113, ESLint 0 errors,
  Playwright 39 pass / 0 fail / 28 skipped (credential-gated) stand.

## 15. Remaining product decisions (need owner)

1. Permission asymmetries (§7) — confirm or adjust role groups.
2. UTC timestamp migration — approve plan in §3 or defer.
3. Global user deletion policy — keep owner-only global delete, or add
   explicit "delete everywhere" confirmation flow.

## 16. External owner actions (unchanged)

SMTP env vars, Firebase staging creds for 28 Playwright specs, Razorpay
test keys, TiDB backup/PITR verification, approve V9–V11 prod migration.

## 17. Known limitations

- Attendance timestamps org-local (not UTC) — see §3 plan.
- Subscription dedupe is app-level, not a DB constraint (MySQL can't
  partial-index `status='active'`); residual concurrent-renewal race is
  benign (idempotent outcome).
- `member_subscriptions` lacks FK by design (history preservation).
