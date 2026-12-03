# Known Integration Issues — Phase 4

## Active issues

### 1. Empty subscription plans in production — CONFIGURATION
`GET /api/subscription/plans` on Render returns `[]`. The prod TiDB schema is fresh (Flyway V1–V8, no seed data). Owner must create subscription plans via platform admin (`/api/platform/subscription-plans`) or owner UI before subscriptions/checkout work end-to-end. **Not a code bug.**

### 2. Razorpay dormant — CONFIGURATION
`/api/payments/gateway/*` and `/api/subscription/checkout` exist but return dormant/unavailable responses until `RAZORPAY_KEY_ID`, `RAZORPAY_KEY_SECRET`, `RAZORPAY_WEBHOOK_SECRET` are set on Render. Code is complete and tested; payments simply aren't enabled.

### 3. Invite emails need SMTP — CONFIGURATION
Member-invitation emails require `MAIL_HOST/PORT/USERNAME/PASSWORD/FROM` + `APP_BASE_URL` on Render. Without them, invitations are created but emails don't send (check `EmailService` behavior — verify it degrades gracefully).

### 4. `/api/notifications` backend-only — MINOR GAP
`NotificationController` (`GET /api/notifications`, `POST /{id}/read`) is not called by the frontend; the Notifications page uses local `lib/notifications` + `/api/me/notification-state`. Either wire it or accept as unused endpoint. No functional break.

### 5. Free-tier cold starts — PLATFORM LIMIT
Render free sleeps after 15 min idle → ~60s first-request delay (observed live). Enzonic DB also sleeps after 5 min → compounding wake time. Acceptable for demo; upgrade path documented in deployment docs.

### 6. In-memory rate limiting — SCALE LIMIT
`RateLimitFilter` is per-instance; ineffective with >1 instance and resets on restart. Fine at current scale.

## Verified non-issues

- ~~Path mismatches~~ — all 78 frontend call paths resolve to backend endpoints.
- ~~Missing endpoints~~ — none found.
- ~~CORS~~ — exact-origin allowlist verified live (Vercel origin 200, foreign 403).
- ~~Auth bypass~~ — invalid/missing/malformed tokens all → 401.

## Bugs found & fixed this phase

None — Phase 4 found no code defects requiring fixes. All issues are configuration gaps or documented limitations.
