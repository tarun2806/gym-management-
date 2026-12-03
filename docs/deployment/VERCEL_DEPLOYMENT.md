# GymPro Frontend — Vercel Deployment Guide

## Project settings (Vercel dashboard → Project → Settings)

| Setting | Value |
|---|---|
| Framework Preset | Vite (auto-detected) |
| Root Directory | `frontend` |
| Build Command | `npm run build` (default) |
| Output Directory | `dist` (default) |
| Install Command | `npm install` (default; `npm ci` also fine — lockfile committed) |
| Node.js | 22.x (set via Project Settings → Node.js Version, or `.nvmrc`) |

`frontend/vercel.json` already configures: framework=vite, buildCommand, outputDirectory=dist,
SPA rewrite `/(.*) → /index.html`, and security headers (nosniff, DENY framing, Referrer-Policy).

## Environment variables (Project → Settings → Environment Variables)

Set for **Production** (and Preview if desired):

| Variable | Value | Public? |
|---|---|---|
| `VITE_API_BASE_URL` | `https://gympro-backend-0owr.onrender.com` | Yes (browser-visible) |
| `VITE_FIREBASE_API_KEY` | from Firebase Console → project `gym-management-1d3a8` → web app config | Yes (public by design) |
| `VITE_FIREBASE_AUTH_DOMAIN` | `gym-management-1d3a8.firebaseapp.com` | Yes |
| `VITE_FIREBASE_PROJECT_ID` | `gym-management-1d3a8` | Yes |
| `VITE_FIREBASE_STORAGE_BUCKET` | `gym-management-1d3a8.firebasestorage.app` | Yes |
| `VITE_FIREBASE_MESSAGING_SENDER_ID` | `628806560510` | Yes |
| `VITE_FIREBASE_APP_ID` | `1:628806560510:web:a858803858f30d965713af` | Yes |
| `VITE_RAZORPAY_KEY_ID` | Razorpay key id (optional — payments dormant) | Yes |
| `VITE_CONTACT_EMAIL` | public contact email (optional) | Yes |

**Never set on Vercel:** `FIREBASE_SERVICE_ACCOUNT_JSON`, `DB_*`, `MAIL_PASSWORD`,
`RAZORPAY_KEY_SECRET`, `RAZORPAY_WEBHOOK_SECRET`, `PLATFORM_ADMIN_EMAILS` — backend-only.

## Deploy steps

1. vercel.com → Sign up/login → **Add New → Project** → import `tarun2806/gym-management-`
2. Root Directory: `frontend` → Framework auto-detects Vite
3. Add the env vars above (Production scope)
4. Deploy → note the generated `*.vercel.app` URL
5. Give me the URL → Phase 3 wires backend `CORS_ALLOWED_ORIGINS` + `APP_BASE_URL` to it

## Post-deploy smoke checks

- `https://<app>.vercel.app/` loads; refresh on `/members` (or any deep route) does not 404
- Login with a real account works; dashboard loads
- DevTools → Network: API calls go to the Render backend URL, not localhost
- Console: no errors; no secrets in bundle (`view-source` / `dist` scan already clean)
