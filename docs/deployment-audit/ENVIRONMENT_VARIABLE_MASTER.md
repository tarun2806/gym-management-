# Phase 4 — Environment Variable Master Sheet

Placeholders only — never commit real values. "Secret" = server-side only; "Public" = safe in frontend bundle.

## A. Vercel — frontend (Project → Settings → Environment Variables, Production)

| Variable | Req | Source | Placeholder | Class | Dashboard |
|---|---|---|---|---|---|
| `VITE_FIREBASE_API_KEY` | Yes | Firebase Console → Web app config | `AIzaSy…` | Public | Vercel |
| `VITE_FIREBASE_AUTH_DOMAIN` | Yes | same | `gym-management-1d3a8.firebaseapp.com` | Public | Vercel |
| `VITE_FIREBASE_PROJECT_ID` | Yes | same | `gym-management-1d3a8` | Public | Vercel |
| `VITE_FIREBASE_STORAGE_BUCKET` | Yes | same | `gym-management-1d3a8.firebasestorage.app` | Public | Vercel |
| `VITE_FIREBASE_MESSAGING_SENDER_ID` | Yes | same | `628806560510` | Public | Vercel |
| `VITE_FIREBASE_APP_ID` | Yes | same | `1:628806560510:web:…` | Public | Vercel |
| `VITE_API_BASE_URL` | Yes | Render service URL | `https://gympro-api.onrender.com` | Public | Vercel |
| `VITE_RAZORPAY_KEY_ID` | No | Razorpay (dormant) | leave blank | Public | Vercel |
| `VITE_CONTACT_EMAIL` | No | your choice | `hello@example.com` | Public | Vercel |

Note: `databaseURL`/`measurementId` from the Firebase snippet are NOT used — app has no RTDB/analytics.

## B. Render — backend (Service → Environment)

| Variable | Req | Source | Placeholder | Class |
|---|---|---|---|---|
| `PORT` | Auto | Render injects | — | system |
| `SPRING_PROFILES_ACTIVE` | Yes | set manually | `production` | public |
| `DB_URL` | Yes | MySQL provider console | `jdbc:mysql://HOST:3306/gympro?useSSL=true&requireSSL=true&verifyServerCertificate=true` | secret |
| `DB_USER` | Yes | MySQL provider | `gympro` | secret |
| `DB_PASSWORD` | Yes | MySQL provider | `••••••` | secret |
| `FIREBASE_PROJECT_ID` | Yes | Firebase Console | `gym-management-1d3a8` | public |
| `FIREBASE_SERVICE_ACCOUNT_JSON` | Yes | Firebase → Service accounts → Generate key (whole JSON, single line) | `{"type":"service_account",…}` | **secret** |
| `CORS_ALLOWED_ORIGINS` | Yes | Vercel URL | `https://gympro-xyz.vercel.app` | public |
| `PLATFORM_ADMIN_EMAILS` | Yes | your vendor emails | `you@example.com` | public |
| `APP_BASE_URL` | Yes | Vercel URL | `https://gympro-xyz.vercel.app` | public |
| `MAIL_HOST` | Optional | SMTP provider | `smtp.gmail.com` | public |
| `MAIL_PORT` | Optional | same | `587` | public |
| `MAIL_USERNAME` | Optional | Gmail/provider | `you@gmail.com` | secret |
| `MAIL_PASSWORD` | Optional | app password | `••••••` | secret |
| `MAIL_FROM` | Optional | sender address | `GymPro <noreply@…>` | public |
| `RAZORPAY_KEY_ID`/`RAZORPAY_KEY_SECRET`/`RAZORPAY_WEBHOOK_SECRET` | No | leave blank — dormant | — | secret |

## C. Database provider credentials

| Item | Source | Notes |
|---|---|---|
| JDBC host/port | Provider console | e.g. `xxx.enzonic.com:3306` |
| Database name | you choose | `gympro` (empty, Flyway builds schema) |
| DB user/password | Provider console | scope to single schema, no root |
| TLS mode | Provider docs | determines `DB_URL` params — verify cert chain; never `verifyServerCertificate=false` |
| Backup schedule | Provider console | note retention (Enzonic free = 1 day) |

## Never expose
`FIREBASE_SERVICE_ACCOUNT_JSON`, `DB_PASSWORD`, `MAIL_PASSWORD`, `RAZORPAY_*_SECRET`, E2E credentials — server-side only.
