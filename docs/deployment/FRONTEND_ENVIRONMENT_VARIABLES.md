# Frontend Environment Variables — Reference

All `VITE_*` variables are inlined into the browser bundle at build time.
**Everything under `VITE_*` is public.** Never put secrets in them.

Source of truth: `frontend/src/lib/firebase.js`, `src/lib/api.js`, and `import.meta.env` scan.

| Variable | Required | Purpose | Where used | Safe to expose |
|---|---|---|---|---|
| `VITE_API_BASE_URL` | **Yes (prod)** | Spring Boot API origin. In dev, falls back to `http://localhost:8090`; in prod there is **no fallback** — must be set or API calls fail | `src/lib/api.js` | Yes |
| `VITE_FIREBASE_API_KEY` | Yes | Firebase Web API key (public by design) | `src/lib/firebase.js` | Yes |
| `VITE_FIREBASE_AUTH_DOMAIN` | Yes | Firebase auth domain | `src/lib/firebase.js` | Yes |
| `VITE_FIREBASE_PROJECT_ID` | Yes | `gym-management-1d3a8` | `src/lib/firebase.js` | Yes |
| `VITE_FIREBASE_STORAGE_BUCKET` | Yes | Firebase storage bucket | `src/lib/firebase.js` | Yes |
| `VITE_FIREBASE_MESSAGING_SENDER_ID` | Yes | FCM sender id | `src/lib/firebase.js` | Yes |
| `VITE_FIREBASE_APP_ID` | Yes | Firebase web app id | `src/lib/firebase.js` | Yes |
| `VITE_RAZORPAY_KEY_ID` | Optional | Razorpay checkout key (publishable). Dormant until backend keys configured | payments pages | Yes (publishable key) |
| `VITE_CONTACT_EMAIL` | Optional | Public contact address | contact/marketing pages | Yes |

## Backend-only variables (NEVER on Vercel)

`DB_URL`, `DB_USER`, `DB_PASSWORD`, `FIREBASE_SERVICE_ACCOUNT_JSON`,
`FIREBASE_SERVICE_ACCOUNT_PATH`, `PLATFORM_ADMIN_EMAILS`, `MAIL_*`,
`RAZORPAY_KEY_SECRET`, `RAZORPAY_WEBHOOK_SECRET`, `CORS_ALLOWED_ORIGINS`,
`APP_BASE_URL`, `SPRING_PROFILES_ACTIVE` — all belong to Render env vars.

See `backend/.env.example` for the backend contract.
