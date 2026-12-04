# Environment Variable Inventory

## Frontend (`frontend/.env` — build-time, Vite `VITE_*` are public-by-design)

| Variable | Purpose | Required | Where to obtain | Frontend-safe? |
|---|---|---|---|---|
| `VITE_FIREBASE_API_KEY` | Firebase Web SDK init | Yes | Firebase Console → Project settings → Web app | Yes (public by design) |
| `VITE_FIREBASE_AUTH_DOMAIN` | Auth redirects | Yes | same | Yes |
| `VITE_FIREBASE_PROJECT_ID` | Project id | Yes | same | Yes |
| `VITE_FIREBASE_STORAGE_BUCKET` | SDK config completeness | Yes | same | Yes |
| `VITE_FIREBASE_MESSAGING_SENDER_ID` | SDK config completeness | Yes | same | Yes |
| `VITE_FIREBASE_APP_ID` | SDK config completeness | Yes | same | Yes |
| `VITE_API_BASE_URL` | Backend origin | Yes (prod) | Render service URL | Yes |
| `VITE_RAZORPAY_KEY_ID` | Checkout key id | No — leave blank | Razorpay dashboard (dormant) | Yes (public key only) |
| `VITE_CONTACT_EMAIL` | Marketing contact display | No | your choice | Yes |

Dev fallback: `import.meta.env.DEV` → `http://localhost:8090`; prod builds have **no** localhost fallback (audit fix, `lib/api.js:2`).

## Backend (`backend` — runtime env, never commit values)

| Variable | Purpose | Required | Where to obtain |
|---|---|---|---|
| `PORT` | Listen port | Auto on Render | platform-injected |
| `DB_URL` | JDBC URL | Yes | `jdbc:mysql://HOST:3306/DB?useSSL=true&requireSSL=true&verifyServerCertificate=true` (+ provider CA params) |
| `DB_USER` / `DB_PASSWORD` | DB credentials | Yes | MySQL host console |
| `FIREBASE_PROJECT_ID` | Token verify project | Yes | Firebase Console |
| `FIREBASE_SERVICE_ACCOUNT_PATH` | SA JSON **file** path | Local dev only | `backend/firebase-service-account.json` (gitignored) |
| `FIREBASE_SERVICE_ACCOUNT_JSON` | SA JSON **inline** | Implemented — `FirebaseAuthProvider.resolveCredentials()` (JSON → path → ADC) | Firebase Console → Service accounts → Generate key |
| `CORS_ALLOWED_ORIGINS` | Browser origin allowlist | Yes (prod) | `https://<app>.vercel.app` (+ custom domain) |
| `PLATFORM_ADMIN_EMAILS` | Vendor bootstrap allowlist | Yes | comma-separated admin emails |
| `APP_BASE_URL` | Links in emails | Yes | frontend URL |
| `MAIL_HOST`/`MAIL_PORT`/`MAIL_USERNAME`/`MAIL_PASSWORD`/`MAIL_FROM` | SMTP invite emails | Optional (feature degrades gracefully) | Gmail app password or SMTP provider |
| `RAZORPAY_KEY_ID`/`RAZORPAY_KEY_SECRET`/`RAZORPAY_WEBHOOK_SECRET` | Payments | **Leave blank — dormant** | Razorpay dashboard (do not set) |
| `MIGRATION_IMPORT_DIR` | One-shot Firestore import | No — leave unset | n/a |
| `app.ratelimit.*` | Rate limit tuning | Optional | defaults fine |
| `app.cors.allowed-origins` | (same as CORS_ALLOWED_ORIGINS) | — | — |

## E2E only (never in prod)

`E2E_PORT`, `E2E_API_BASE_URL`, `E2E_DB_NAME` (= `gympro_it`), `E2E_PASSWORD`, `E2E_{OWNER,PLATFORM,MEMBER,STAFF,TRAINER,ORGADMIN,BRANCHMANAGER}_EMAIL` — helpers hard-refuse `:8090`/non-`gympro_it` targets.

## CI secrets (`.github/workflows/ci.yml`)

`GITHUB_TOKEN` only — CI runs backend tests, frontend lint/test/build, and Firebase rules tests via the emulator; no deploy jobs, no Firebase credentials required.
