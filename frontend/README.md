# GymPro Frontend

React single-page app for GymPro — marketing site, staff/owner portal, member self-service portal, and platform-admin console. React 19, Vite 7, Tailwind CSS 3, React Router 7, Vitest.

## Requirements

- Node.js 20+ (CI uses Node 22)
- npm
- Backend API running (see [`../backend/README.md`](../backend/README.md))
- Firebase web project (Authentication)

## Quick start

```bash
cp .env.example .env   # fill VITE_FIREBASE_* + VITE_API_BASE_URL
npm install
npm run dev            # http://localhost:5173
```

The dev server proxies nothing — the browser calls the API origin directly via `VITE_API_BASE_URL` (defaults to `http://localhost:8090` in dev, same-origin in production).

## Scripts

```bash
npm run dev            # Vite dev server
npm run build          # production build → dist/
npm run preview        # serve the production build locally
npm run lint           # ESLint (0 errors expected)
npm test               # Vitest run (~350 tests)
npm run test:watch     # Vitest watch mode
npm run test:coverage  # coverage report
```

Playwright E2E specs live in `e2e/` (run via `npx playwright test`; see `playwright.config.js`). Firestore security-rules tests use the Firebase emulator: `npm run test:rules`.

## Project structure

```
src/
  pages/
    marketing/    public site (Home, Pricing, Features, Contact, …)
    platform/     platform-admin console (orgs, plans, activation requests, enquiries)
    payments/     Payments, Billing (invoices), Finance dashboard, Payroll, Expenses
    ...           Members, Attendance, Classes, Trainers, Inventory, Settings, etc.
  components/      shared UI
  lib/
    api.js         fetch wrapper — attaches Firebase ID token + X-Org-Id/X-Branch-Id
    firebase.js    Firebase client init (env-driven)
    services/      per-domain API service modules
  context/         auth + organization context
e2e/               Playwright specs
firestore-tests/    Firestore rules tests (emulator)
```

## API integration & auth

- `src/lib/api.js` is the single HTTP client. Every request carries `Authorization: Bearer <Firebase ID token>` plus `X-Org-Id` / `X-Branch-Id` tenant headers.
- Auth is Firebase Authentication (email/password + Google). There are no frontend roles — the backend resolves role and org membership from the token's UID; the UI only hides/shows navigation.
- Organization context comes from the signed-in user's memberships; switching orgs/branches updates the headers for all subsequent calls.
- All `VITE_*` values are public by design (they ship to the browser). **Never put secrets in `VITE_*` vars** — server secrets live in `backend/.env` / Render only.

## Environment variables

See `.env.example`. Required: six `VITE_FIREBASE_*` values and `VITE_API_BASE_URL`. Optional: `VITE_RAZORPAY_KEY_ID` (public key only — the secret stays server-side), `VITE_CONTACT_EMAIL`.

## Deployment

- **Vercel**: auto-deploys `main`; config in `vercel.json`. See [`docs/deployment/VERCEL_DEPLOYMENT.md`](../docs/deployment/VERCEL_DEPLOYMENT.md).
- Production build: `npm run build` → static `dist/` served by Vercel.
