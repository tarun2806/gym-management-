# Notification Workflows — Phase 5K

## What exists

**In-app (working)**:
- `MeController`: `GET/POST /api/me/notification-state`, `/api/me/notification-state/read` — per-user read/unread persistence (V3/V4 migrations).
- `MeController`: `GET/PUT /api/me/preferences` — notification preferences stored per user.
- Frontend `Notifications.jsx` + `lib/notifications` — local aggregation + state sync.

**Backend-only (unused by frontend)**:
- `NotificationController` `/api/notifications` GET list, `POST /{id}/read` — generic notification feed exists but UI doesn't call it.

**Email (config-blocked)**:
- `EmailService` (Spring Mail) — used for member invitations; requires `MAIL_*` env vars.
- No SMTP credentials configured on Render → emails silently unavailable (verify graceful degradation — check EmailService error handling before relying on invites in prod).

## Event coverage

| Event | In-app | Email |
|---|---|---|
| Member invitation | ✅ (invite record + redeem flow) | ⏳ needs SMTP |
| Subscription expiry | partial (status transitions; no confirmed alert emission) | ⏳ |
| Booking confirm/cancel | partial (state changes; no push notification verified) | — |
| Attendance | n/a (staff tool) | — |
| Expired membership | ✅ status → Inactive via scheduler; member-facing alert unverified | ⏳ |

## Gaps

1. Wire `NotificationController` feed into the Notifications page OR remove dead endpoint — owner decision (minor).
2. SMTP credentials — owner must supply real Gmail/app-password; I will not invent them.
3. Proactive expiry/booking notification jobs — `MembershipExpiryScheduler` exists; booking/expiry notification emission not confirmed.

## Recommendation

Phase 5 scope for notifications is **complete for in-app state**; email is infrastructure-blocked, not code-blocked.
