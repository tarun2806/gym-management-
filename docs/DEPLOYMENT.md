# GymPro Deployment & Operations

Production: frontend on **Vercel**, backend on **Render** (Docker), database on **TiDB Cloud**, auth on **Firebase**. Detailed provider guides: [`deployment/RENDER_DEPLOYMENT.md`](deployment/RENDER_DEPLOYMENT.md), [`deployment/VERCEL_DEPLOYMENT.md`](deployment/VERCEL_DEPLOYMENT.md), [`deployment/BACKEND_ENVIRONMENT_VARIABLES.md`](deployment/BACKEND_ENVIRONMENT_VARIABLES.md), [`deployment/FRONTEND_ENVIRONMENT_VARIABLES.md`](deployment/FRONTEND_ENVIRONMENT_VARIABLES.md).

## Architecture

```
Browser ──> Vercel (React SPA, static dist/)
                │  VITE_API_BASE_URL
                ▼
            Render (Spring Boot Docker, port $PORT)
                │  JDBC (TLS)
                ▼
            TiDB Cloud (MySQL-compatible)
                ▲
            Firebase Auth (ID-token verification, Admin SDK)
```

- Frontend and backend are separate deploys; the SPA calls the API cross-origin (CORS allowlist in `CORS_ALLOWED_ORIGINS`).
- No server-side sessions — every request carries a Firebase ID token.

## Backend deployment (Render)

1. Service type: **Docker**, root dir `backend/` (Dockerfile is multi-stage: Maven build → Temurin 25 JRE, non-root user).
2. Env vars (names only — values live in the Render dashboard, never in the repo):
   - Required: `DB_URL` (TiDB JDBC URL with TLS), `DB_USER`, `DB_PASSWORD`, `FIREBASE_PROJECT_ID`, `FIREBASE_SERVICE_ACCOUNT_JSON` (inline JSON — preferred on Render) **or** `FIREBASE_SERVICE_ACCOUNT_PATH`, `SPRING_PROFILES_ACTIVE=production`, `CORS_ALLOWED_ORIGINS`, `APP_BASE_URL`, `PLATFORM_ADMIN_EMAILS`, `APP_INVITE_TOKEN_KEY`.
   - Optional: `MAIL_*` (invite/notification email), `RAZORPAY_*` (subscription + member payments), `GEMINI_API_KEY` (AI diet plans), `APP_PLANS_SEED_ENABLED` (one-shot plan seed — deliberate owner-approved restart only), `PORT` (Render injects).
3. Health check: `GET /api/health` → `{"status":"ok"}`.
4. **Flyway runs at startup**: on each deploy, pending migrations apply automatically. Migrations are additive and safe, but a failed migration blocks startup — check Render logs for `Successfully applied` / `validated`.
5. `DatasourceSafetyGuard` + `SPRING_PROFILES_ACTIVE=production` fail fast if config is missing or a non-production datasource URL is detected.

## Frontend deployment (Vercel)

1. Project rooted at `frontend/`; `vercel.json` holds framework/build settings.
2. Env vars: `VITE_API_BASE_URL` (production API origin), six `VITE_FIREBASE_*` values, optional `VITE_RAZORPAY_KEY_ID`, `VITE_CONTACT_EMAIL`. All `VITE_*` values are public — never put secrets in them.
3. Build: `npm run build` → `dist/`; auto-deploys `main`.

## Security

- **AuthN**: Firebase ID tokens verified server-side on every `/api/**` request (`FirebaseTokenFilter`); public endpoints are an explicit allowlist in `SecurityConfig`.
- **AuthZ**: RBAC via `organization_memberships` (owner/admin/branch_manager/trainer/staff/member) + platform admins; org/branch isolation enforced server-side in `OrgContextService` — not just hidden in the UI.
- **Secrets**: server secrets only in `backend/.env` (gitignored) or host env vars. `.env.example` files document names only. `firebase-service-account.json` is gitignored — verify it never gets committed.
- **Transport**: HTTPS everywhere; TiDB JDBC requires TLS (`sslMode=VERIFY_IDENTITY` in production URL).
- **Rate limiting**: `RateLimitFilter` on sensitive endpoints (in-memory, per instance).
- **Payments**: amounts resolved server-side from plan records; Razorpay HMAC signature verification before activation; webhook signature-verified.
- **Audit**: `system_logs` for sensitive mutations; financial records are never hard-deleted (cancel preserves rows).

## Database operations

- **Migrations**: Flyway V1–V27 applied automatically at backend startup. Never edit applied migrations; new changes = new `V<n>__*.sql`.
- **Backups**: `scripts/backup-db.sh` (mysqldump) + TiDB Cloud point-in-time recovery — confirm the backup schedule in the TiDB console. `scripts/restore-db.sh` for restores; `scripts/smoke-test.sh` for post-deploy checks.
- **Legacy**: `scripts/export-firestore.mjs` / `backup-firestore.mjs` + `backend/src/main/java/com/gympro/api/migration/` are one-shot Firestore→MySQL tooling (`MIGRATION_IMPORT_DIR`); inactive unless configured.

## Health, monitoring & incident recovery

- **Health**: `GET /api/health`. Render/Vercel also expose deploy logs.
- **Cold starts**: Render free tier sleeps after ~15 min idle — first request may take ~60 s.
- **Failed deploy**: check Render build/deploy logs; a failed Flyway migration leaves the app down until fixed — do **not** edit the applied migration; write a corrective `V<n+1>` migration instead.
- **Rollback**: Vercel → promote previous deployment; Render → redeploy previous image. DB rollbacks use TiDB PITR or `restore-db.sh` — coordinate before restoring over live data.
- **Runbooks**: `docs/operations/TIDB_DISASTER_RECOVERY_RUNBOOK.md`, `docs/release/ROLLBACK_AND_RECOVERY_PLAN.md`, `docs/release/DATABASE_BACKUP_AND_RESTORE_RUNBOOK.md`, `docs/release/PRODUCTION_DEPLOYMENT_RUNBOOK.md`.

## CI

`.github/workflows/ci.yml`: backend `mvn test` against a MySQL 8.4 service container; frontend lint/build/tests on Node 22. CI has read-only permissions and no deploy keys.
