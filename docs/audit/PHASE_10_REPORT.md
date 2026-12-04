# Phase 10 Report — Security, Privacy & Operational Hardening

## 1. Executive summary

Focused security/privacy audit across authentication, tenant isolation,
data exposure, API security, lifecycle, payments, dependencies and frontend.
**No new code-level vulnerabilities were confirmed.** All suspected areas
were verified against the implementations hardened in Phases 1–9. Two
dependency advisories were found that cannot be fixed without a breaking
Firebase upgrade — documented as risks, not patched blindly. Zero code
changes were made this phase; that is the honest result.

## 2. Files inspected

- `security/SecurityConfig.java`, `FirebaseTokenFilter.java`,
  `FirebaseAuthProvider.java`, `RateLimitFilter.java`
- All `@RequestBody` signatures across controllers (mass-assignment check)
- `application.yml`, `ProductionConfigValidator.java`
- `frontend/src/lib/api.js`, `OrganizationContext.jsx`, `App.jsx`,
  `ProtectedRoute`, `vite.config.js`, `index.html`
- `package-lock.json` (npm audit), Flyway V1–V11 (prior phase)

## 3. Areas audited & findings

### A. Authentication/session — PASS
- Firebase ID token verified on every protected route via
  `FirebaseTokenFilter`; memberships resolved from MySQL (authoritative),
  not client claims.
- Token email/`email_verified` synced from verified claims only; verified
  state never downgraded by stale claims.
- Platform-admin promotion only via server-side `PLATFORM_ADMIN_EMAILS`
  env allow-list matched against the verified token email.
- Stateless sessions, CSRF disabled correctly (Bearer-token auth, no
  cookies → CSRF not applicable).
- No auth bypass via dev/fallback config; missing Firebase config →
  tokens fail verification → 401.

### B. Tenant/branch isolation — PASS (verified Phases 2–6, re-confirmed)
- `X-Org-Id`/`X-Branch-Id` validated server-side against active
  membership; resource IDs checked for org ownership; list/detail/update/
  aggregate endpoints org-scoped; platform admin separate.
- Regression coverage exists (`ControllerBranchIsolationTest`,
  `Phase5OperationsTest`, `Phase6ReliabilityTest`).

### C. Sensitive data/privacy — PASS
- No `dangerouslySetInnerHTML`/`innerHTML` anywhere in `frontend/src`.
- No secrets in source (grep for key patterns: clean; Settings/Login hits
  were password-form fields, not credentials).
- Firebase ID tokens obtained via `getIdToken()` in memory — never written
  to localStorage/sessionStorage. Storage holds only org/branch IDs and UI
  prefs.
- Logs contain no tokens/credentials (Phase 4 fix verified).

### D. API security — PASS
- CORS: explicit allow-list via `CORS_ALLOWED_ORIGINS`; production
  validator rejects localhost origins in prod.
- Rate limiting on sensitive POSTs (owner register/validate-key, invite
  redeem, payment verify) — 20 req/60s per IP+path.
- **Mass assignment: clean** — every controller takes `Map<String,Object>`
  or DTO, never a JPA entity; fields whitelisted per-endpoint.
- No native/concatenated SQL; JPQL parameterized; `ddl-auto=validate`,
  `open-in-view=false`.
- No file-upload endpoints exist.

### E. Lifecycle — PASS
- Org-scoped deactivate, last-owner lock, ownership transfer, invite
  redeem/revoke/resend, owner-only global delete — all verified in
  Phases 4–6; unchanged per instructions.

### F. Payments — PASS
- Checkout signature verify, webhook raw-body HMAC, `razorpay_payment_id`
  idempotent lookup, `(org, idempotency_key)` unique + replay/conflict,
  status whitelist, server-side amounts, member↔org validation.

### G. Dependencies/config — 2 advisories (documented, not force-fixed)
- `websocket-driver@0.7.5` — **critical** DoS advisories; transitive via
  `firebase → @firebase/database → faye-websocket`. The app imports only
  `firebase/app`, `firebase/auth`, `firebase/firestore` — the database SDK
  is bundled but **unused** (tree-shaken out of the client bundle). Fix
  requires a breaking Firebase major change; proposed separately.
- `@grpc/grpc-js ≤1.13.5` — **high** (4 advisories); transitive via
  Firebase Admin/Firestore deps. Same remediation path.
- `firebase@12.19.0` itself is current; audit's suggested "fix" is a
  downgrade — rejected.
- Config: no debug flags, no actuator exposure, no dev-only endpoints,
  all secrets env-driven. Dev-default DB URL contains
  `allowPublicKeyRetrieval=true` (localhost-only default; production URL
  comes from env and is validated by `ProductionConfigValidator`).

### H. Frontend — PASS
- Route guards via `ProtectedRoute` + `requiredCapability`; role-based
  redirects; no sensitive data in bundles (Firebase web config is
  public-by-design); `lang="en"`, `translate="no"`, `notranslate` +
  meta marker preserved; Vite build emits no source maps.

## 4. Confirmed vulnerabilities found

**None at code level.** The two dependency advisories (§G) are the only
findings; both are in unused/transitive paths and require a planned
Firebase upgrade rather than a hotfix.

## 5. Fixes implemented

None — no confirmed code defect justified a change. Inventing changes to
appear productive would violate the phase rules.

## 6. Tests executed

- Backend `mvn clean test`: **157/157** (re-run this phase).
- Frontend Vitest: **113/113** (6 files). ESLint: **0 errors, 51 warnings**
  (pre-existing warnings, unchanged baseline). Production build: success,
  no source maps emitted.
- Playwright: not re-run (no code changed); last result 39 pass /
  0 fail / 28 skipped stands.

## 7. Remaining risks

- Dependency advisories pending Firebase upgrade plan (owner decision on
  timing; low real exposure — unused paths).
- All Phase 8/9 external blockers unchanged (SMTP, staging Firebase creds,
  Razorpay test keys, TiDB console).

## 8. External dependencies required

Same owner-action list as Phase 9 — no new ones introduced.

## 9. Production changes

**None.** No commits, pushes, deploys, migrations, or env changes.
Working tree contains only Phase 9's `MemberController.java` dedupe guard
and audit docs.
