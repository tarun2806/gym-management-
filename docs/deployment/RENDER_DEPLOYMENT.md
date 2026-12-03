# GymPro Backend — Render Deployment

## Live endpoints (verified 2025-12-03)

| Service | URL | Status |
|---|---|---|
| Frontend (Vercel) | https://gympro-taupe-ten.vercel.app | LIVE — HTTP 200, SPA rewrite works |
| Backend (Render) | https://gympro-backend-0owr.onrender.com | LIVE — `/api/health` → `{"status":"ok"}` |

## Render service configuration

| Setting | Value |
|---|---|
| Runtime | Docker — `backend/Dockerfile` (multi-stage Maven → Temurin 25 JRE, non-root) |
| Root directory | `backend` |
| Port | Render injects `PORT`; Dockerfile healthcheck + Spring honor it |
| Health check | `GET /api/health` → `{"status":"ok"}` |
| Spring profile | `SPRING_PROFILES_ACTIVE=production` (required — enables fail-fast validator) |
| Region | Singapore (ap-southeast-1) — co-located with TiDB Cloud gateway |
| Plan | Free tier — 512 MB RAM, sleeps after 15 min idle (~1 min cold start) |

## Environment variables (Render → Environment)

See `BACKEND_ENVIRONMENT_VARIABLES.md`. Critical:

- `DB_URL` — TiDB Cloud JDBC with **verified TLS** (`sslMode=VERIFY_IDENTITY` or provider CA). Never `useSSL=false`/`verifyServerCertificate=false`.
- `DB_USER` / `DB_PASSWORD` — TiDB app user (strong password)
- `FIREBASE_PROJECT_ID` = `gym-management-1d3a8`
- `FIREBASE_SERVICE_ACCOUNT_JSON` — full service-account JSON pasted as secret (inline mode; no file on Render)
- `CORS_ALLOWED_ORIGINS` = `https://gympro-taupe-ten.vercel.app` (exact origin, no trailing slash, no wildcard)
- `APP_BASE_URL` = `https://gympro-taupe-ten.vercel.app` (used in invite emails)
- `SPRING_PROFILES_ACTIVE` = `production`
- Optional: `MAIL_*` (invite emails), `RAZORPAY_*` (payments — dormant until configured)

## Verified live behavior

- Preflight `OPTIONS /api/members` from Vercel origin → **200**, echoes exact origin, allows `authorization,content-type` + all methods
- `GET /api/members` no token → **401** with correct CORS header
- Disallowed origin (`evil.example.com`) → **403**
- Public endpoints: `/api/health` 200, `/api/subscription/plans` 200, `/api/owner/validate-key` 405 (POST-only — correct)
- Cold start observed: first request ~60s timeout then healthy (free-tier sleep wake)

## Startup chain (must all pass or deploy fails)

FirebaseAdmin init → HikariCP/TiDB connect → Flyway validate V1–V8 (schema already at V8 — no-op) → Hibernate `ddl-auto=validate` → `ProductionConfigValidator` (rejects localhost CORS/DB, TLS-disabled DB_URL, missing Firebase creds) → Tomcat on `$PORT`.
