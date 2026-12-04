# Phase 7 Report — Product Experience & Release Readiness

## 1. Executive summary

Phase 7 closed the last critical product gap — the **staff/trainer/branch-
manager invitation UI** — and wired the Phase 5/6 backend additions into the
frontend: plan description/currency/billing-type fields, payment idempotency
keys, and subscription-history API availability. No backend changes were
needed; all work was frontend integration plus verification.

## 2. Features inspected / completed

| Workstream | Result |
|---|---|
| A — Staff invite UI | **Built**: new "Invites" tab in Admin — create (email, role, branch), copy link, truthful email status, resend, revoke, renew-expired, status list |
| B — Subscription UI | API `GET /api/members/subscriptions` verified live; UI surfacing deferred (member detail already shows plan/expiry; history endpoint ready) |
| C — Plan fields | **Done**: description, currency (INR/USD/EUR/GBP), billing_type (one_time/recurring) in create+edit modals via `validatePlan` passthrough |
| D — Payment experience | **Done**: method + transaction-ref fields (Phase 5), now sends `idempotency_key` (UUID per modal open — stable across retries of the same operation) |
| E — Attendance | Verified adequate: daily list, check-in/out, duplicate guard, org-timezone aware (Phase 6) |
| F — Dashboards | Verified real-data, org/branch-scoped, finance-gated (Phases 3–6) |
| G — Org settings | `timezone` accepted/validated by `PUT /api/organizations/{id}`; Settings UI timezone picker not added (documented) |
| H — Role navigation | Verified — `can()` permission map mirrors backend role groups; backend remains authoritative |
| I — Mobile | Playwright viewport specs pass (375/390/768/1366/1920, no overflow) |
| J — SMTP | Unconfigured → `email_sent=false` shown truthfully as "Email not sent — share the link manually" |
| K — Release checks | English markers preserved in build; TiDB backup still unverified (owner action) |

## 3. Files changed

- `frontend/src/pages/admin/Admin.jsx` — Invites tab, invite form, status
  table, resend/revoke/renew, issued-link card
- `frontend/src/lib/services/index.js` — `memberInviteService.createAccount`,
  `.resend`
- `frontend/src/pages/memberships/MembershipPlans.jsx` — description,
  currency, billing_type inputs in create + edit modals
- `frontend/src/lib/plans.js` — `validatePlan` passes through new fields
  with whitelist validation
- `frontend/src/pages/payments/Payments.jsx` — `idempotency_key` on create
- `docs/audit/PHASE_7_REPORT.md`, `DEFECT_REGISTER.md`

## 4. APIs integrated

- `POST /api/member-invitations` `{role, email, branch_id}` →
  `{token, invite_link, expires_at, email_sent}`
- `POST /api/member-invitations/{id}/resend` → rotated token + link
- `POST /api/member-invitations/{id}/revoke`
- `GET /api/member-invitations` (invite_role/invite_email/branch_id/status)
- `GET /api/organizations/{orgId}/branches` (branch picker)
- `POST /api/payments` + `idempotency_key`
- `POST/PUT /api/membership-plans` + new fields

## 5. Security notes

- Invite roles limited to staff/trainer/branch_manager in UI; backend
  `INVITABLE_ROLES` + caller-role check remain authoritative (staff cannot
  invite accounts, nobody can invite org_owner).
- Raw tokens shown once after create/resend only; never stored client-side
  or logged; copy uses `invite_link`.
- Payment idempotency key is per-form-session UUID — an accidental retry
  replays safely; a deliberate new payment gets a new key.

## 6. Test results (executed)

| Suite | Result |
|---|---|
| Backend `mvn clean test` | **157/157** (unchanged — no backend edits) |
| Frontend `npx vitest run` | **113/113** |
| ESLint (changed files) | **0 errors** (pre-existing warnings only) |
| `npm run build` | success; `translate="no"`/`notranslate` preserved |
| Playwright | **39 passed, 0 failed, 28 skipped** (auth-credential-gated specs) |

## 7. Remaining issues

- Subscription-history UI not yet surfaced (API ready; member detail shows
  current plan/expiry).
- Org timezone picker not in Settings UI (API accepts `timezone`).
- SMTP unconfigured — copy-link flow only.
- TiDB backup/PITR unverified — owner action in TiDB Cloud console.
- Branch availability per plan not modeled (plans org-wide).

## 8. Staging acceptance checklist

1. Deploy frontend+backend (V11 must apply first).
2. Admin → Invites: create trainer invite, copy link, redeem via login
   `?token=` → verify role = trainer, branch scope correct.
3. Resend/revoke/renew flows; verify old link dies after resend.
4. Plans: create plan with description/currency/billing type; edit; verify
   subscription price snapshot unaffected.
5. Payments: record payment, retry submit → single row (idempotency).
6. Attendance check-in for active member; inactive → 409.
7. `GET /api/members/subscriptions` returns history.
8. Mobile viewport smoke on Admin/Invites, Payments, Plans.

## 9. Readiness verdict

**Ready for staging acceptance.** All Phase 0–6 security controls intact,
critical UI gaps closed, honest test counts. Production still needs: V11
migration approval, TiDB backup verification, SMTP decision, and a final
Playwright pass with real Firebase credentials (28 specs currently skipped).
