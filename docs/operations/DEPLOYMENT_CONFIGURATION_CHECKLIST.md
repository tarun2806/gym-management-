# Deployment Configuration Checklist

Every variable below was read from source. **Never paste secret values into
chat, tickets, or this repo.** Set them in the platform's env UI only.

## Render — backend (`gympro-backend`)

| Variable | Source | Required | Purpose |
|---|---|---|---|
| `DB_URL` | `application.yml` datasource | ✅ prod | JDBC URL to TiDB Cloud (SSL on) |
| `DB_USER` / `DB_PASSWORD` | `application.yml` | ✅ prod | TiDB credentials |
| `PORT` | `server.port` | Render sets | Usually auto |
| `FIREBASE_PROJECT_ID` | `firebase.project-id` | ✅ | Firebase project |
| `FIREBASE_SERVICE_ACCOUNT_JSON` | `firebase.service-account-json` | ✅ prod | Inline Admin SDK JSON (preferred over path on Render) |
| `FIREBASE_SERVICE_ACCOUNT_PATH` | `firebase.service-account-path` | alt | Path variant for non-container envs |
| `CORS_ALLOWED_ORIGINS` | `app.cors.allowed-origins` | ✅ prod | e.g. `https://gympro-taupe-ten.vercel.app` — must NOT contain localhost in prod (validator enforces) |
| `APP_BASE_URL` | `app.base-url` | ✅ | Used in invite links |
| `PLATFORM_ADMIN_EMAILS` | `FirebaseTokenFilter` | ✅ if platform admin needed | Comma-separated emails; promotion only via verified token email |
| `SPRING_MAIL_HOST`/`PORT`/`USERNAME`/`PASSWORD` | `spring.mail` | optional | SMTP; absent → `email_sent=false`, copy-link still works |
| `MAIL_FROM` | `app.mail-from` | with SMTP | Sender address |
| `RAZORPAY_KEY_ID` / `RAZORPAY_KEY_SECRET` / `RAZORPAY_WEBHOOK_SECRET` | `razorpay.*` | optional | Test keys for pre-production verification; live keys only for production |
| `MIGRATION_IMPORT_DIR` | `migration.import-dir` | leave unset | One-shot Firestore importer; disabled when empty |

Health check: `GET /api/health` (permitAll, liveness only).
Logging: no debug flags in `application.yml`; keep default INFO.

## Vercel — frontend (`gympro-taupe-ten`)

| Variable | Source | Required | Purpose |
|---|---|---|---|
| `VITE_API_BASE_URL` | `src/lib/api.js` | ✅ | e.g. `https://gympro-backend-0owr.onrender.com` |
| `VITE_FIREBASE_*` (apiKey, authDomain, projectId, appId, …) | `src/lib/firebase.js` | ✅ | Firebase **web** config — public by design, safe to expose |

Build: `npm run build` (Vite). No sourcemaps emitted.
`index.html` already carries `lang="en"`, `translate="no"`,
`class="notranslate"`, `<meta name="google" content="notranslate">`.

## Validation already enforced in code

`ProductionConfigValidator` fails startup in prod if CORS origins are
blank/localhost or other unsafe defaults — do not bypass it.
