# GymPro Staging Acceptance Checklist

Use against a staging deployment (never production data).

## Pre-flight
- [ ] Backend deployed with Flyway V9–V11 applied; `/api/health` → `{"status":"ok"}`
- [ ] Frontend `VITE_API_BASE_URL` points to staging backend
- [ ] CORS allows only staging frontend origin
- [ ] Firebase config is the intended project; Razorpay in **test mode**
- [ ] SMTP env vars set OR copy-link flow confirmed working
- [ ] TiDB snapshot taken before migrations

## Accounts (isolated staging personas)
- [ ] platform_admin, org_owner, org_admin, branch_manager, staff, trainer, member — one per role, plus one UID belonging to two orgs (trainer in A, member in B)

## Authentication
- [ ] Login/logout, wrong password rejected, session restore, expired token → 401, protected routes redirect

## Owner onboarding
- [ ] Activation key redeem → org + first branch + org_owner membership in one transaction; retry does not duplicate

## Invitations
- [ ] Staff/trainer/branch_manager invite → copy link → accept via `?token=` → correct role + branch
- [ ] Resend rotates token (old link dead); revoke blocks accept; expired invite rejected; `email_sent` truthful

## Members & subscriptions
- [ ] Create member, assign plan → subscription row with price snapshot
- [ ] Plan change → old sub cancelled, new row appended; history shows both
- [ ] Member view modal shows subscription history; member portal sees only own data

## Payments
- [ ] Record offline payment (cash/UPI) with method + ref; retry same `idempotency_key` → single row; different payload same key → 409
- [ ] Invalid status/method → 400; foreign member_id → 400
- [ ] Razorpay test checkout → signature-verified success; tampered signature → 400; duplicate webhook → no duplicate row

## Attendance
- [ ] Check-in active member → present; duplicate same-day → 409; inactive member → 409; check-out works
- [ ] Org timezone change → "today" follows org-local date; history preserved

## Tenant & branch isolation
- [ ] Same UID in Gym A (trainer) + Gym B (member): switching org changes effective role; `X-Org-Id`/`X-Branch-Id` tampering gains nothing
- [ ] Deactivate user in Gym A → Gym B unaffected; global account intact
- [ ] org_admin cannot modify org_owner; last owner cannot be removed even concurrently; transfer works then ex-owner may leave

## Dashboards & settings
- [ ] Owner dashboard: real counts, revenue + pending payments (finance roles only)
- [ ] Branch manager sees only own branch; member portal personal data only
- [ ] Timezone select saves and persists; invalid tz → 400

## Mobile
- [ ] 320/375/390/430px: no horizontal overflow on login, dashboard, members, payments, attendance, invites, plans

## Language
- [ ] All pages English; refresh/logout/browser-locale change does not switch language; no Spanish strings in UI

## Phase 11 verification status

Statuses: PASS = verified by automated tests/code review; BLOCKED = needs
owner credentials/access; NOT TESTED = requires staging runtime.

| Area | Status | Evidence / blocker |
|---|---|---|
| Backend health endpoint | PASS (code) | `/api/health` permitAll; staging runtime NOT TESTED |
| Frontend availability | PASS | Build succeeds; deployed URL needs staging re-verify |
| Firebase authentication | BLOCKED | Needs staging Firebase project + test accounts |
| Org onboarding / activation key | NOT TESTED | Requires staging runtime + key |
| Role & branch isolation | PASS (tests) | `ControllerBranchIsolationTest`, Phase 5/6 suites — 157/157 |
| Member management | PASS (tests) | Phase 5 ops tests |
| Staff invitations | PASS (tests) | Phase 4/6/7 — lifecycle verified; SMTP send BLOCKED |
| Subscription history | PASS (tests+UI) | Phase 6/8 — API + member modal |
| Attendance & timezone | PASS (tests) | Phase 6 org-zone logic; UTC migration pending approval |
| Payment idempotency | PASS (tests) | Phase 6 — replay/conflict/concurrency |
| Razorpay test-mode e2e | BLOCKED | Needs test keys — see RAZORPAY_STAGING_TEST_PLAN.md |
| Email delivery | BLOCKED | Needs `SPRING_MAIL_*` — see SMTP_SETUP_AND_VERIFICATION.md |
| Error handling | PASS | Phase 10 audit — status codes, no leaks |
| Mobile responsiveness | PASS (partial) | Playwright viewport specs pass; authenticated flows NOT TESTED |
| English-only UI | PASS | Markers verified in build; deployed check pending |
| DB backup verification | BLOCKED | TiDB console — see TIDB_DISASTER_RECOVERY_RUNBOOK.md |
| Automated suites | PASS | Backend 157/157, Vitest 113/113, ESLint 0 errors, Playwright 39 pass/28 skipped |

## Sign-off
- [ ] All critical items pass → approve production deploy of backend (V9–V11) + frontend
- [ ] Record date, tester, environment, and any failures with evidence

## Phase 12 final certification

See `FINAL_STAGING_ACCEPTANCE_REPORT.md` for the 25-area evidence table.
Final verdict: **B — STAGING READY** (15 PASS / 6 BLOCKED / 2 NOT TESTED /
0 FAIL). Blocked items all require owner credentials or console access;
see `docs/operations/` runbooks for exact steps.
