# GymPro Security Audit Report — Phase 1

Date: 2025-12-03 · Scope: full repository (`frontend/`, `backend/`, CI, infra files)
Method: source inspection, git tracking/history scan, credential-pattern grep, test-suite review.

## Executive summary

The application has been through multiple hardening phases (tenant isolation, RBAC,
rate limiting, Firebase Admin fail-fast, deployment prep). **No critical or high
vulnerabilities were found in tracked source.** Remaining findings are
configuration/hygiene items, mostly already remediated in this phase.

## Findings

### Critical — none found

### High — none found in tracked source

### Medium

| # | Finding | Status |
|---|---|---|
| M1 | `.env.*` variant files (e.g. `.env.production`) were not gitignored — only `.env` and `.env.local` | **FIXED** — added `.env.*` + `!.env.example` to `.gitignore` |
| M2 | No `backend/.env.example` — backend env contract was undocumented | **FIXED** — created with placeholders only |
| M3 | In-memory `RateLimitFilter` is per-instance — ineffective behind multiple Render instances | Documented; requires edge/shared limiter at scale (see Remediation Report) |

### Low

| # | Finding | Notes |
|---|---|---|
| L1 | Firebase token revocation (`checkRevoked`) not enforced per-request | Acceptable trade-off; tokens are short-lived (~1h). Revisit if session revocation is required |
| L2 | No centralized audit-log table for admin actions | Events table exists for domain events; dedicated audit trail is a roadmap item |
| L3 | Backend error responses are generic by design; verify no stack traces leak in prod profile | Spring Boot default is safe; ProductionConfigValidator guards prod misconfig |
| L4 | `server/` legacy Express directory still in repo | Not deployed; recommend removal in a cleanup PR (contains no secrets — verified) |

### Credential exposure scan — CLEAN

- `git ls-files` sensitive-pattern scan: only `frontend/.env.example` (placeholders).
- Git history (`--diff-filter=A`) for `.env`, service-account JSON, PEM files: **zero commits ever added them**.
- Working tree: `backend/.env`, `backend/firebase-service-account.json` present locally but **ignored and untracked**.
- Hardcoded-secret grep (`sk_live`, `rzp_live`, `AIza…`, `PRIVATE KEY`, password literals) across tracked `.java/.js/.jsx/.yml`: **no matches**.
- Firebase web API key in `frontend/.env.example` pattern is public-by-design; real values live only in untracked `.env`.

## Verified security controls (already in place)

- **AuthN**: Firebase ID token verification via Admin SDK; signature + expiry validated by SDK; invalid/missing → 401.
- **Fail-closed**: production profile throws on missing Firebase credentials (no silent unauthenticated mode).
- **AuthZ/RBAC**: role claims + org memberships enforced in `OrgContextService`; branch scoping; platform-admin separation.
- **Tenant isolation**: org/branch checks on every business controller; covered by `ControllerBranchIsolationTest`, `RepositoryIsolationTest`, `MemberControllerAuthzTest`, `AdminRoleEscalationTest`.
- **Public surface**: only health, plans, activation-key validation, webhooks, CORS preflight are unauthenticated (`PublicApiSecurityTest` verifies).
- **Rate limiting**: `RateLimitFilter` on sensitive endpoints.
- **CORS**: explicit origin list via `CORS_ALLOWED_ORIGINS`; production validator rejects localhost origins.
- **DB**: parameterized JPA/Hibernate (no string-concatenated SQL found); `ddl-auto=validate`; Flyway V1–V8 immutable.
- **Prod config validator**: rejects localhost CORS/DB URLs and TLS-disabled `DB_URL` under `production` profile.
- **Headers**: `vercel.json` sets nosniff, DENY framing, Referrer-Policy; backend is API-only (no HTML served).
- **CSRF**: not applicable — stateless Bearer-token API, no cookies/session auth.
- **XSS**: React escapes output by default; no `dangerouslySetInnerHTML` with user data found.
- **Secrets**: server-side only; `VITE_*` vars contain no secrets; SA JSON never logged.

## Test evidence

- Backend: **108/108** JUnit tests pass (auth, RBAC, tenant/branch isolation, subscriptions, Firebase provider unit tests).
- Frontend: Vitest suite + Playwright E2E (67 tests) previously verified against isolated `gympro_it`.

## Remaining risks requiring owner action

See `SECURITY_REMEDIATION_REPORT.md` and `CREDENTIAL_ROTATION_CHECKLIST.md`.
