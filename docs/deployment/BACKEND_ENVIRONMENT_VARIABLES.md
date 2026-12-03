# Backend Environment Variables — Render Reference

All variables are set in **Render Dashboard → Service → Environment**. Never commit them.
Names verified against `application.yml`, `@Value` injections, and `ProductionConfigValidator`.

## Required for production

| Variable | Purpose | Example (placeholder) | Secret? |
|---|---|---|---|
| `DB_URL` | TiDB Cloud JDBC URL, verified TLS | `jdbc:mysql://gateway01.ap-southeast-1.prod.aws.tidbcloud.com:4000/gympro?sslMode=VERIFY_IDENTITY` | No (but contains host) |
| `DB_USER` | TiDB database user | `gympro_app` | Yes |
| `DB_PASSWORD` | TiDB password | — | **Yes** |
| `FIREBASE_PROJECT_ID` | Firebase project | `gym-management-1d3a8` | No |
| `FIREBASE_SERVICE_ACCOUNT_JSON` | Inline SA JSON (Render has no file mount) | paste full JSON | **Yes** |
| `CORS_ALLOWED_ORIGINS` | Allowed browser origins | `https://gympro-taupe-ten.vercel.app` | No |
| `APP_BASE_URL` | Public app URL for emails/links | `https://gympro-taupe-ten.vercel.app` | No |
| `SPRING_PROFILES_ACTIVE` | Enables prod fail-fast validation | `production` | No |
| `PORT` | **Set by Render automatically** — do not set manually | — | No |

## Optional

| Variable | Purpose | Secret? |
|---|---|---|
| `MAIL_HOST` / `MAIL_PORT` / `MAIL_USERNAME` / `MAIL_PASSWORD` / `MAIL_FROM` | SMTP for member-invite emails | `MAIL_PASSWORD` yes |
| `RAZORPAY_KEY_ID` | Razorpay publishable key | No |
| `RAZORPAY_KEY_SECRET` | Razorpay secret | **Yes** |
| `RAZORPAY_WEBHOOK_SECRET` | Webhook HMAC secret | **Yes** |
| `APP_RATELIMIT_MAX_REQUESTS` / `APP_RATELIMIT_WINDOW_SECONDS` / `APP_RATELIMIT_TRUSTED_PROXIES` | Rate-limit tuning | No |
| `JAVA_TOOL_OPTIONS` | Heap tuning (Dockerfile defaults `-XX:MaxRAMPercentage=75.0`) | No |
| `MIGRATION_IMPORT_DIR` | Legacy import path (unused in prod) | No |

## Local-only (never on Render)

`FIREBASE_SERVICE_ACCOUNT_PATH` (file path — meaningless in container), E2E vars (`E2E_*`), dev defaults.

## Production validator enforces

- `FIREBASE_PROJECT_ID` present
- `FIREBASE_SERVICE_ACCOUNT_JSON` **or** `_PATH` present
- `CORS_ALLOWED_ORIGINS` non-blank and contains no `localhost`
- `DB_URL` non-blank, no `localhost`, and no `useSSL=false`/`requireSSL=false`/`verifyServerCertificate=false`
