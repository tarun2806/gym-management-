# GymPro Repository Security Audit — Round 20

Date: 2026-12-05 · Branch audited: `security/repository-audit` (from `main` @ `77257c7`) · Verdict: **CONDITIONAL PASS**

## 1. Executive summary

The repository's security posture is **good and evidence-backed**. No P0/P1 findings were confirmed. Secrets hygiene is clean in tracked files **and** full Git history (53 commits reviewed). Firebase rules deny all retired business collections; backend authorization is server-side, membership-driven, and tenant-scoped. The principal residual risks are operational: PR #1's blanket `*.sql` ignore would silently block future Flyway migrations, GitHub Actions use mutable version tags, dev-dependency CVEs exist (none ship to production), and the Firestore rules' legacy `users/{uid}.role` path can disagree with MySQL (harmless today because no client uses Firestore for business data).

## 2. Scope

- Full tracked tree + complete Git history (secret patterns, deleted files, env files).
- PR #1 (`security/repository-hardening`, 5 commits) — every changed file reviewed.
- `firestore.rules`, Firebase init (client + Admin SDK), auth chain, `OrgContextService`, platform-admin guards, payment webhook, rate limiting, CORS, datasource safety, CI workflow, `scripts/`.
- Tests run: backend `mvn clean test`, frontend Vitest, ESLint, Vite build, **Firestore emulator rules suite (165 tests — newly executed this round)**.

## 3. Security architecture (verified)

- **AuthN:** Firebase ID token verified server-side by `FirebaseTokenFilter` via Admin SDK; project pinned (`firebase.project-id` must match service-account `project_id`; mismatch = startup failure); fails closed in production.
- **AuthZ:** MySQL `organization_memberships` is authoritative — client claims/roles never grant privileges. `OrgContextService.requireMembership/requireRole` enforces active status, org scoping, branch pinning (`resolveBranchId` validates against org branches), role allowlists, and subscription standing.
- **Platform admin:** `users.platform_admin` DB flag only; promoted solely from server-side `PLATFORM_ADMIN_EMAILS` matched against the verified token email; every `/api/platform/**` endpoint calls `requirePlatformAdmin()`.
- **Tenant isolation:** every business controller resolves org via `X-Org-Id` + membership; member self-service confined to `/api/me/*`.
- **Public surface:** onboarding requests rate-limited (5/hr), key validation/registration rate-limited, Razorpay webhook + checkout HMAC-SHA256 verified with constant-time compare and idempotency.
- **Frontend:** no Firestore client usage in app code; role routing is UX-only — backend remains authoritative; degraded identity shows explicit unavailable state (Round 19).

## 4. Secret scanning — PASS

Method: `git grep` over tracked files + `git log -p -S` across all 53 commits for private-key blocks, `client_email`, JDBC URLs with embedded credentials, Razorpay/GitHub/Slack tokens, passwords.

- **No real credentials found** in tracked files or history.
- Only hits: a **generated test key** in `FirebaseAuthProviderTest` (`%s` placeholder, not a credential) and env-var *references* in `server/firebase.js` (deleted legacy file — never contained values).
- `backend/.env` (prod TiDB creds) is gitignored and **untracked** — confirmed via `git ls-files`.
- `frontend/.env` (Firebase **web** config) is public-by-design config shipped in the JS bundle — not a secret; the Admin service-account key is the sensitive artifact and is nowhere in the repo.
- `.env.example` files contain placeholders only.

## 5. Firebase findings

- `firestore.rules`: default-deny catch-all; all retired collections (`members`, `trainers`, `classes`, `attendance`, `payments`, `workout_plans`, …) explicitly `if false`; `organization_memberships` writes pinned (doc ID = uid, `user_id` immutable, `platform_admin` not assignable, org_id immutable on update); `branches` org_id/manager_id pinned; `users/{uid}` role immutable on update, create forced to `member` + verified email; `system_logs` append restricted to caller's orgs.
- **Emulator verification: 165/165 rules tests PASS** (this round — previously skipped; port 8080 conflict with an unrelated Docker container worked around via temp config on 8085).
- `callerRole()` still reads Firestore `users/{uid}.role` for `isPlatformAdmin()`/`isEmailVerified()` — a **legacy path that can disagree with MySQL** (`users.platform_admin`). Impact today: nil for business data (no client Firestore usage); `system_logs` org-scoping could theoretically mis-evaluate for admins whose Firestore role doc is stale. **P3 — do not change without a migration plan; rules deploy requires separate approval.**
- Admin SDK pinned to expected project; Firestore is used only by the env-gated one-shot `MigrationImportRunner` (read-only import; never modifies Firestore).

## 6. Authentication & authorization — PASS

Verified: token verification fails closed; custom claims cannot elevate (memberships from MySQL); platform admin unassignable via org APIs (`AdminController` org-assignable role list excludes it); inactive/suspended memberships rejected (`"active"` filter); branch managers cannot move branches across orgs (branch `org_id` pinned + `resolveBranchId` org validation); every platform endpoint guarded; missing profile fails safe (401/403, no silent elevation — Round 19 added explicit degraded state).

## 7. CI/CD & supply chain

- `.github/workflows/ci.yml`: backend tests (MySQL service), frontend lint/unit/audit/build, Firestore rules emulator tests. **No deploy job, no secrets used, no artifact uploads.**
- Actions use mutable major tags (`actions/checkout@v4`, `setup-java@v4`, `setup-node@v4`) — **P3: pin to commit SHAs** for supply-chain hardening.
- `npm audit`: **19 vulnerabilities (5 high, 14 moderate)** — all in the **devDependency tree** (`firebase-tools` → `tar`/`glob`/`uuid`, `@grpc/grpc-js`); none ship in the production bundle. CI already fails on `--audit-level=critical` (none critical). **P3: run `npm audit fix` (non-breaking) at next dependency window.**

## 8. Dangerous scripts assessment

| Script | Class | Notes |
|---|---|---|
| `backup-db.sh` | Sensitive, env-driven | `DB_*` env vars, `--single-transaction`; can target prod if env pointed there — operator responsibility |
| `restore-db.sh` | Destructive-capable, safeguarded | **Refuses to restore over source DB**; requires explicit target schema |
| `backup-firestore.mjs` / `export-firestore.mjs` | Read-only utilities | Require service-account credentials; never modify Firestore |
| `create-temp-admin.mjs` | **Sensitive admin tool — obsolete** | Creates Auth user + `users/{uid}` role; reads `../.env` (likely broken path anyway); superseded by backend owner-onboarding |
| `migrate-to-custom-claims.js` | Obsolete one-time migration | Custom claims are not the authz source anymore |
| `migrate-to-multi-tenant.js` | Obsolete one-time migration | Firestore→multi-tenant migration already executed/superseded by MySQL |

References to the three obsolete scripts exist **only in historical audit docs** — no package.json/README/CI references. PR #1's removal is justified.

## 9. Datasource & production safety — PASS

`DatasourceSafetyGuard` refuses TiDB Cloud URLs outside the `production` profile; `application-local.yml` hardcodes localhost:3307 (env cannot override); test profile uses isolated `gympro_it`; `spring-dotenv` loads `backend/.env` but local profile datasource wins; all secrets are `${ENV:}` placeholders in `application.yml`; `ProductionConfigValidator` fails fast on missing prod config (CORS origins, etc.).

## 10. Application security spot-checks — PASS

No `dangerouslySetInnerHTML`/`eval` in app code; payment webhook signature-verified on raw body, constant-time HMAC, idempotent, member_id cross-tenant validated; error responses are generic `{"message":...}`; no sensitive-data logging found; CORS explicit-origin, no credentials; Vercel headers: `nosniff`, `X-Frame-Options: DENY`, `Referrer-Policy` (CSP absent — P3 recommendation).

## 11. PR #1 assessment — **APPROVE WITH ONE REQUIRED FIX**

| Change | Verdict |
|---|---|
| `.gitignore` env/secret coverage | Correct — `.env.example` files remain committable (`!**/.env.example` negations verified) |
| **`*.sql` blanket ignore** | **DEFECT — blocks future Flyway migrations.** Current `db/migration/*.sql` files are already tracked so unaffected, but any new `V15__*.sql` would be silently ignored. **Required fix: add `!backend/src/main/resources/db/migration/*.sql`** |
| `*.pem/*.key/*.p12/*.jks` etc. | Correct additions |
| `contents: read` CI permission | Compatible — workflow only checks out and runs tests; no writes/artifacts/gh CLI |
| Removal of 3 legacy scripts | Safe — obsolete one-time migrations/admin tool; only historical docs reference them |
| No regressions | None found |

## 12. Test results

| Suite | Command | Result |
|---|---|---|
| Backend | `mvn clean test` | **287/287 PASS** |
| Frontend unit | `npx vitest run` | **213/213 PASS** |
| Firestore rules | `firebase emulators:exec` + rules vitest | **165/165 PASS** (port workaround; standard `npm run test:rules` blocked by unrelated Docker container on :8080) |
| ESLint | `npx eslint src` | 0 errors (52 pre-existing warnings) |
| Build | `npm run build` | Success |
| Playwright e2e | — | **BLOCKED** — requires live Firebase/backend credentials |
| Dependency audit | `npm audit` | 19 vulns, all dev-only (see §7) |

## 13. Remaining risks

- **P3** Firestore rules legacy `users/{uid}.role`/`callerRole()` divergence from MySQL — needs a planned migration before rules cleanup.
- **P3** Mutable GitHub Action tags; dev-dep CVEs; missing CSP header; `*.sql` gitignore defect in PR #1.
- **Operational** `backend/.env` holds prod creds locally — protected by gitignore + DatasourceSafetyGuard, but any local compromise exposes them (inherent to local dev; rotation checklist exists in `docs/security/`).

## 14. Production actions requiring separate approval

1. Merge PR #1 **after** adding the `db/migration` `.sql` exception.
2. Deploy updated `firestore.rules` only if/when the legacy `users` role path is formally retired.
3. Credential rotation only if a leak is ever confirmed (none found).
4. `npm audit fix` + action SHA-pinning at next dependency window.
