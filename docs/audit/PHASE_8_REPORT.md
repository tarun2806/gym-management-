# Phase 8 Report — Final Release Certification

## 1. Executive summary

Phase 8 completed the two remaining frontend gaps (subscription-history UI,
timezone settings UI), removed a stray non-English language option, and
re-verified the full regression suite. External certification items that
require owner-held credentials (SMTP, TiDB console, authenticated Playwright
personas, Razorpay test mode) are **blocked, not passed** — documented with
exact manual steps.

**Verdict: B — STAGING READY.** Core security/functionality verified; several
operational verifications remain owner actions before production.

## 2. Repository state

All Phase 0–7 work remains uncommitted in the working tree (backend +
frontend + docs + migrations V9–V11). Nothing committed, pushed, merged or
deployed during any phase.

## 3. Subscription-history UI — DONE

- Member view modal (`Members.jsx`) now fetches
  `GET /api/members/subscriptions?member_id=` and renders plan name, date
  range, price snapshot + currency, and status badge (active/cancelled/
  expired) per row, newest first, scrollable, with loading/empty states.
- Org+branch scoping enforced server-side; member can only see own data via
  portal (unchanged).

## 4. Organization timezone settings — DONE

- Admin → Gym tab now shows an **Organization Timezone** select (7 common
  IANA zones incl. Asia/Kolkata default) inside the Facility card.
- Current value loaded from `GET /api/organizations`; saved via
  `PUT /api/organizations/{id} {timezone}` inside the existing
  "Save Gym Configuration" flow; backend validates IANA ids (400 on invalid).
- Backend already uses `orgZone()` for attendance day boundaries, check-in/
  check-out timestamps, and dashboard daily totals (Phase 6).
- Historical records are not rewritten — timezone affects new day-boundary
  calculations only.

## 5. SMTP / invitation delivery — BLOCKED (documented)

- `EmailService` returns truthful `email_sent=false` when SMTP unset; invite
  UI displays "Email not sent — share the link manually".
- Required env vars (Render): `SPRING_MAIL_HOST`, `SPRING_MAIL_PORT`,
  `SPRING_MAIL_USERNAME`, `SPRING_MAIL_PASSWORD`, `GYMPRO_MAIL_FROM`.
- Copy-link invitations fully functional; tokens hash-only, single-use,
  expiring; resend rotates token; email failure does not consume invite.

## 6. TiDB backup & recovery — BLOCKED (owner console check)

Cannot be verified from the repository. Owner must confirm in TiDB Cloud
console: automated backup schedule, retention window, PITR availability.
Recommendation stands: take a manual snapshot before applying V11 to prod.
V11 itself is additive + backfill-only — low-risk rollback (drop new
table/columns/indexes).

## 7. Authenticated Playwright — BLOCKED

28 of 67 specs are credential-gated (real Firebase personas: owner, platform
admin, staff, trainer, member, branch_manager, org_admin). They require
approved staging test-account credentials via env config — none were
provided, so **authenticated E2E is not certified**. Unauthenticated suite:
39 passed / 0 failed / 28 skipped — reported separately, skips not counted.

## 8. Multi-organization security — code-verified, E2E blocked

Backend guarantees verified by unit/integration tests (157/157):
per-org membership resolution, deterministic role selection, branch pinning,
`X-Org-Id`/`X-Branch-Id` validation, org-scoped queries everywhere,
deactivation preserving other orgs, last-owner row-lock. Live two-org
Firebase-UID E2E remains part of the blocked authenticated suite.

## 9. Razorpay — code-reviewed, e2e blocked

Signature verification, webhook HMAC, idempotent payment-id handling and
test-mode separation are implemented and unit-covered. Live test-mode
checkout/webhook certification needs Razorpay test keys — owner action.
Frontend redirect is never treated as proof (verified in code).

## 10. Subscription renewal & expiry — verified at API level

Plan assign → `member_subscriptions` row with price snapshot; plan change →
previous sub `cancelled` + new row; expiry derived from `expiry_date`;
dashboard exposes `expired_members`/`expiring_soon`; history immutable.
Covered by `Phase6ReliabilityTest` + `Phase5OperationsTest`.

## 11. Mobile responsiveness — verified

Playwright viewport specs (375/390/768/1366/1920 marketing + shell) pass
with no horizontal overflow; mobile hamburger nav works. New Invites tab
and subscription-history modal use responsive grid/flex + scrollable tables.

## 12. Security audit — no new findings

Phase 8 changes are display-only + one settings write through the existing
authorized endpoint. Prior-phase controls intact: Firebase UID identity,
platform/org separation, tenant+branch isolation, last-owner lock, hashed
invitation tokens, payment idempotency, Razorpay signature checks,
org-scoped audit logs, English-only UI markers.

## 13. Staging configuration

- Frontend `VITE_API_BASE_URL` must point at staging backend; CORS allow-list
  is env-driven (`app.cors.allowed-origins`).
- Flyway V9–V11 pending on production DB — apply only with approval after
  snapshot.
- `/api/health` liveness-only, no infra leakage.
- No secrets in repo; `.env` files untracked.

## 14. Database migration status

V9 (invite fields), V10 (payment/plan fields), V11 (idempotency,
timezone, member_subscriptions + backfill) — all validated on `gympro_it`,
Hibernate `validate` clean. None applied to production.

## 15. Files changed (Phase 8)

- `frontend/src/pages/members/Members.jsx` — subscription history in view modal
- `frontend/src/pages/admin/Admin.jsx` — timezone selector + save wiring;
  removed Hindi/Spanish language options (English-only)
- `docs/audit/PHASE_8_REPORT.md`, `STAGING_ACCEPTANCE_CHECKLIST.md`,
  `DEFECT_REGISTER.md`

## 16. Test results (executed this phase)

| Suite | Result |
|---|---|
| Backend `mvn clean test` | 157/157 (no backend changes — Phase 6 result stands) |
| Frontend Vitest | **113/113** |
| ESLint | **0 errors** (warnings only, pre-existing) |
| `npm run build` | success; English markers preserved |
| Playwright | **39 passed / 0 failed / 28 skipped** |

## 17. Skipped/blocked tests

- 28 Playwright specs — need staging Firebase test credentials.
- SMTP delivery e2e — needs SMTP env config.
- Razorpay test-mode e2e — needs test keys.
- TiDB backup verification — needs console access.

## 18. Unresolved issues

- Authenticated E2E personas not executed (credentials).
- Production migrations V9–V11 not applied.
- SMTP, Razorpay test mode, TiDB PITR unverified.
- Attendance timestamps remain org-local `LocalDateTime` (documented).

## 19. Manual owner actions

1. Provide staging test credentials → run authenticated Playwright suite.
2. Configure SMTP env vars on Render → verify `email_sent=true`.
3. Verify TiDB Cloud backups/PITR; snapshot before V9–V11.
4. Set Razorpay test keys → run payment certification.
5. Review + approve commit/push/deploy of the full Phase 0–8 changeset.

## 20. Release verdict

**B — STAGING READY.** Not C: authenticated E2E, backup evidence, SMTP and
Razorpay e2e remain unverified pending owner credentials/access. No
critical code defects known; all automated suites green.
