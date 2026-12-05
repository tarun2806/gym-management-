# Round 12 — Baseline

Date: 2026-12-05 · Branch `main` @ `3ec308e` (+3 untracked audit docs, README edit this round).

## Repository baseline

| Item | Value |
|---|---|
| Git | `main`, clean except untracked `docs/audit/ROUND_9/10/11` + this round's docs; `git diff --check` clean |
| Backend | Java 25, Spring Boot 3.5.6, Maven — 99 main / 19 test Java files |
| Frontend | React 19, Vite 7, JS/JSX — 72 source files; Vitest + Testing Library; Playwright (9 spec files, 29 tests) |
| DB | MySQL/TiDB, Flyway V1–V11 (11 migrations, all applied in prod) |
| Auth | Firebase Auth (client) + Firebase Admin SDK `verifyIdToken` (server, fail-closed, project-identity enforced) |
| Firestore | Rules-only usage: auth + org-scoped collections; all business data denied to clients; **live rules verified byte-identical to repo** (Round 8) |
| CI | `.github/workflows/ci.yml` — backend job + validate job (lint, Vitest, npm audit, rules emulator, build). Latest run on `3ec308e`: **success** |
| Deploy | Vercel (`frontend/vercel.json`, SPA rewrite + security headers) · Render (`backend/Dockerfile`, `SPRING_PROFILES_ACTIVE=production`) |
| Scripts | `scripts/` — export-firestore.mjs, backup/restore-db.sh, migrate-to-custom-claims.js, migrate-to-multi-tenant.js, create-temp-admin.mjs |
| Other | `netlify.toml` (stale duplicate of vercel.json — Netlify not used), `firebase.json`, `firestore.indexes.json`, `backups/` (gitignored SQL dump), `.vite/` cache |

## Test inventory (verified counts)

- Backend `mvn test`: **182/182**
- Frontend `vitest run`: **113/113**
- Firestore rules emulator: **165/165**
- Playwright unauthenticated specs (routes + mobile): **34/34**
- Authenticated Playwright: 29 specs exist, **skip without E2E credentials** (by design)

## Documentation inventory

~65 Markdown files in `docs/` organized by topic (architecture, audit, deployment, deployment-audit, features, integration, operations, qa, release, security) + root `README.md`. Many are historical phase reports; `docs/audit/` holds the Round 1–12 evidence chain. No consolidation performed beyond README accuracy fixes — the topic-directory structure is already coherent and reports are traceability evidence.

## Known limitations (carried forward, verified)

- Authenticated production workflows unverified (no approved test env — Round 11 decision)
- Razorpay dormant; SMTP unconfigured (documented in README Known Limitations)
- Prod DB has 2 users / 0 orgs — owner onboarding not yet executed
- `netlify.toml` obsolete but harmless (Vercel is the deploy target)
- `DietPlans.jsx` sends hardcoded `org_id: "default-org"` — **harmless**: backend derives org from `X-Org-Id` header + membership check, ignoring body org_id (P3 cosmetic)

## Not inspected line-by-line

`node_modules`, `target/`, `.vite/`, `dist/` (generated), `backups/*.sql.gz` (binary dump). All first-party source files were covered across Rounds 2–12 audits; this round re-verified integration points rather than re-reading every file.
