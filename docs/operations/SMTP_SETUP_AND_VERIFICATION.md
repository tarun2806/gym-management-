# SMTP Setup & Verification

Invitation emails are **optional**: without SMTP, invites still work via
copyable link and `email_sent=false` is reported truthfully.

## Required env vars (Render backend)

From `application.yml` (`spring.mail.*`):

- `SPRING_MAIL_HOST` (default `smtp.gmail.com`)
- `SPRING_MAIL_PORT` (default `587`)
- `SPRING_MAIL_USERNAME`
- `SPRING_MAIL_PASSWORD` (app password for Gmail, not account password)
- `MAIL_FROM` (sender; default `gympro@localhost` — set a real address)

STARTTLS is enabled in config (`mail.smtp.starttls.enable=true`).

## Setup steps [OWNER]

1. Create a mailbox/app-password with the provider (e.g. Gmail App
   Password, or SMTP relay like SendGrid/Mailgun).
2. Set the five vars above in Render → Environment.
3. Redeploy backend; watch logs for mail errors on first invite.

## Staging verification procedure

1. Admin → Invites → create staff invite with a real test email.
2. Expect: `email_sent=true` in response; invite email arrives; link works.
3. Failure case: revoke SMTP (unset vars), resend → `email_sent=false`,
   link still copyable and redeemable.
4. Confirm expired/revoked invites return errors on redeem (already
   covered by backend tests).
5. Confirm no raw token appears in Render logs (Phase 4 fix).

## Expected behavior

| Condition | Result |
|---|---|
| SMTP configured + reachable | `email_sent=true`, email delivered |
| SMTP absent/unreachable | `email_sent=false`, invite + link unaffected |
| Resend | token rotated, old link dead, expiry refreshed |

## Troubleshooting

- `email_sent=false` with SMTP set → check host/port/auth; Gmail needs
  App Password + `MAIL_FROM` matching the account.
- Timeout errors → verify STARTTLS port 587 (or 465 with SSL variant).
- Never log `SPRING_MAIL_PASSWORD`; `EmailService` already avoids it.
