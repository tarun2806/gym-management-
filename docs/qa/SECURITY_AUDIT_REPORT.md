# Security Audit Report — Phase 6B

## Method
Source review of `SecurityConfig`, `FirebaseTokenFilter`, `FirebaseAuthProvider`, `OrgContextService`, `RateLimitFilter`, `ProductionConfigValidator`; git history credential scan; npm audit; live probes against production.

## Findings

### Critical — none in shipped code

### High — none

### Medium

| ID | Finding | Evidence | Remediation |
|---|---|---|---|
| M1 | npm: `websocket-driver <=0.8.1` — 1 critical + DoS advisories | `npm audit` — transitive via `firebase-tools`/`@firebase/database`→`faye-websocket` | Dev-only; run `npm audit fix` (non-breaking) |
| M2 | npm: `@grpc/grpc-js <=1.13.5` — 4 high advisories | transitive via `firebase` (firestore) + `firebase-tools` | App imports `firebase/auth` only; upgrade `firebase` major (breaking) deferred — firestore/grpc unused at runtime |
| M3 | In-memory rate limiter per-instance | `RateLimitFilter` | Acceptable single-instance; move to edge/Redis at scale |

### Low / Informational

| ID | Finding | Note |
|---|---|---|
| L1 | `firebase@12.19.0` vs `@firebase/rules-unit-testing` expecting ^13 | dev-only version mismatch warning |
| L2 | No `checkRevoked` on token verify | ~1h token lifetime; acceptable; enable if instant-revocation needed |
| L3 | No dedicated audit-log table for admin actions | `SubscriptionEvent`/domain events exist; formal audit trail is roadmap |
| L4 | Error responses generic by design | verified no stack-trace leakage in probes |

## Verified controls (live + tests)

- Missing/malformed/invalid bearer → **401** (probed on Render)
- Foreign CORS origin → **403**; allowed Vercel origin → exact echo
- Public surface limited to: `/api/health`, `/api/subscription/plans`, `/api/owner/validate-key`, `/api/payments/gateway/webhook`, `/api/webhooks/**`
- Production profile fails startup on missing Firebase creds / localhost CORS / localhost or TLS-disabled DB_URL
- RBAC + org/branch isolation: 42 dedicated tests pass; cross-tenant denied server-side
- SQLi: parameterized JPA only; no string-concatenated queries found
- Secrets: none in git history, none in `dist/` bundle, none in tracked source
- CSRF: n/a (stateless Bearer API, no cookies)
- XSS: React escaping; no `dangerouslySetInnerHTML` on user data

## Dependency audit commands run

- `npm audit --omit=dev` → 5 vulnerabilities (4 high, 1 critical) — all in devDependency chains
- `mvn org.owasp:dependency-check-maven:check` → plugin failed to resolve/run in this environment (no result); recommend adding OWASP dep-check to CI
