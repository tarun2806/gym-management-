# Frontend Deployment Checklist — Vercel

## Pre-deploy (verified locally)

- [x] Frontend root: `frontend/` — React 19 + Vite + Tailwind, JS/JSX only
- [x] `package.json` + `package-lock.json` committed
- [x] `vercel.json` present: vite preset, `dist` output, SPA rewrite, security headers
- [x] `npm run build` — PASS (~10.7s)
- [x] `npm run lint` — 0 errors (51 pre-existing warnings)
- [x] `npx vitest run` — 113/113 PASS
- [x] `dist/` scan: no `localhost` URLs, no secrets, no service-account material
- [x] `.env.example` documents all `VITE_*` vars; real `.env` gitignored

## Deploy (manual — owner)

- [ ] Vercel account created (Hobby plan, $0)
- [ ] GitHub repo `tarun2806/gym-management-` imported into Vercel
- [ ] Root Directory set to `frontend`
- [ ] All 9 env vars set (Production scope) — see FRONTEND_ENVIRONMENT_VARIABLES.md
- [ ] `VITE_API_BASE_URL=https://gympro-backend-0owr.onrender.com`
- [ ] First deploy completes → record actual `*.vercel.app` URL

## Post-deploy verification

- [ ] Homepage loads over HTTPS
- [ ] Deep-link refresh works (e.g. `/members`, `/login`) — SPA rewrite
- [ ] CSS/fonts/assets load (no 404s in Network tab)
- [ ] Firebase initializes (login page renders, no console errors)
- [ ] Login → dashboard loads → role-appropriate UI
- [ ] API calls target the Render backend (Network tab)
- [ ] No secrets visible in page source or bundle
- [ ] Invalid/expired token → redirected to login (no crash)

## Handoff to Phase 3

- [ ] Provide actual Vercel URL to backend config:
      Render `CORS_ALLOWED_ORIGINS=https://<app>.vercel.app` and
      `APP_BASE_URL=https://<app>.vercel.app` → redeploy backend
- [ ] Verify backend `/api/health` on Render before wiring CORS
- [ ] Smoke test end-to-end: register/login → org creation → member CRUD
