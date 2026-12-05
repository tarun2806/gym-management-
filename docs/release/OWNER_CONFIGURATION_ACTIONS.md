# GymPro — Owner Configuration Actions (Round 15)

Date: 2026-12-05 · Nothing on this page has been executed — all items require explicit owner approval/action. No secrets appear here.

## 1. Immediate: restore backend availability (P0 for acceptance)

Production backend `https://gympro-backend-0owr.onrender.com` accepts TCP 443 but returns no HTTP response (>90s timeout on `/api/health`, `/`, `/api/plans`). Frontend is healthy (200).

**Actions**:
1. Render dashboard → service `gympro-backend` → check status (Suspended? Crashed? Deploying?).
2. Check logs for: `Started GymProApplication`, Flyway errors, Hikari/DB connection failures, OOM.
3. If free-tier spin-down: first request can take ~50s — but >90s with zero bytes suggests a real stall; investigate DB reachability from Render.
4. After recovery verify: `curl https://gympro-backend-0owr.onrender.com/api/health` → `{"status":"ok"}`.

## 2. Platform administrator

- **Variable**: `PLATFORM_ADMIN_EMAILS` (Render env, comma-separated emails).
- **Parsing** (`FirebaseTokenFilter.promotePlatformAdminIfListed`): on each authenticated request, if the user's verified Firebase email matches an entry (case-insensitive), `users.platform_admin` is set true. **Never demotes.**
- **Restart**: env change triggers Render redeploy; no code restart needed beyond that.
- **Lockout note**: removing an email does NOT revoke an already-promoted admin — revocation requires platform-admin action or DB update of `users.platform_admin`. Keep at least one known-good email in the list.
- **Action**: confirm the variable is set on Render with the owner's email; verify by logging in and checking `/platform` loads.

## 3. Firebase authorized domains

- **Required**: `gympro-taupe.vercel.app` (and any preview domain used) in Firebase Console → Authentication → Settings → Authorized domains.
- **Verify**: log in on the production frontend; `signInWithPopup`/redirect must not throw `auth/unauthorized-domain`.
- Backend enforces project identity (`firebase.project-id` must match SA `project_id`) — already validated by `ProductionConfigValidator`.

## 4. Subscription plans (proposal — NOT inserted)

Table `subscription_plans` is platform-admin managed (`/platform/plans` UI or `POST /api/platform/...`). Fields: `name`, `annual_price`, `currency` (INR), `duration_days` (365), `billing_interval`, `trial_eligible`, `features`, `status`.

Proposed seed (owner to confirm pricing — business decision pending):

| name | annual_price | currency | duration_days | trial_eligible | features | status |
|---|---|---|---|---|---|---|
| GymPro Annual | TBD | INR | 365 | true | All modules: members, classes, attendance, billing, reports, multi-branch | active |

Unknowns pending owner decision: price point, trial length, feature gating. App degrades gracefully with zero plans (Subscription page shows "No plans available").

## 5. SMTP (optional for acceptance)

- **Vars**: `MAIL_HOST`, `MAIL_PORT` (587), `MAIL_USERNAME`, `MAIL_PASSWORD`, `MAIL_FROM`, plus `APP_BASE_URL`.
- Without them `EmailService.isConfigured()` = false → invite APIs still create invitations and return the copy-link; UI must surface "email not sent" truthfully (verified in code — `sendMemberInvite`/`sendOrgInvite` return false, never log tokens).
- Any SMTP provider works (SendGrid/SES/Gmail app password); sender domain should have SPF/DKIM for deliverability.
- Action only if email delivery is in acceptance scope; otherwise document copy-link flow as accepted limitation.

## 6. Razorpay (optional for acceptance)

- **Vars**: `RAZORPAY_KEY_ID`, `RAZORPAY_KEY_SECRET`, `RAZORPAY_WEBHOOK_SECRET` (backend); `VITE_RAZORPAY_KEY_ID` (frontend, public key id only).
- **Webhook**: Razorpay dashboard → webhook → `https://gympro-backend-0owr.onrender.com/api/payments/webhook` (verify exact path in `PaymentGatewayController` before configuring) with the webhook secret; events: payment.captured/failed.
- **KYC**: Razorpay account activation (business KYC) required for live keys; test keys (`rzp_test_*`) work for acceptance without full KYC.
- **Safe-disabled**: with keys unset, subscription checkout shows dormant state; no payment paths reachable. Payments can launch post-acceptance.
- Action only if payment flows are in acceptance scope; use **test mode** keys for acceptance, never live keys for test transactions.

## 7. Acceptance credentials (needed for authenticated testing)

Set locally (never commit) or provide via secrets manager:

```
E2E_API_BASE_URL=https://gympro-backend-0owr.onrender.com   # or authorized isolated backend
E2E_PASSWORD=<shared test password>
E2E_OWNER_EMAIL / E2E_PLATFORM_EMAIL / E2E_MEMBER_EMAIL /
E2E_STAFF_EMAIL / E2E_TRAINER_EMAIL / E2E_ORGADMIN_EMAIL / E2E_BRANCHMANAGER_EMAIL
E2E_DB_NAME=gympro_it   # only for destructive test ops — must NOT be prod
```

Helpers refuse `:8090` dev backend and require `gympro_it` for destructive ops — safe by design.

## 8. Approval checklist before any production write

- [ ] Owner approves supervised org "Acceptance Test Gym" + 7 participant accounts (fictional data)
- [ ] Owner approves which features are in scope (recommend: exclude live payments; include invites via copy-link)
- [ ] Backend confirmed healthy
- [ ] E2E credentials provided or manual walkthrough scheduled
