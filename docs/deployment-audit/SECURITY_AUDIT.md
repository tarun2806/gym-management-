# Security Audit — Production Readiness

## Verified strong

- **Auth**: Firebase ID tokens verified server-side via Admin SDK; fails closed when credentials absent (`FirebaseAuthProvider.java:57-60`). Signature, expiry, revocation all enforced by `verifyIdToken`.
- **Authorization**: memberships resolved from MySQL per request (`FirebaseTokenFilter.java:100-105`) — revocation is immediate; JWT claims never trusted for roles. `OrgContextService` enforces org + branch scope server-side on every tenant endpoint (all 26 controllers verified).
- **Platform admin**: no implicit tenant inheritance (fixed in `OrganizationContext`/`App.jsx`); vendor scope only.
- **Webhooks**: Razorpay webhook requires HMAC-SHA256 over raw body; rejects when secret unset (`PaymentGatewayController.java:160-165`). Checkout signature verified before trusting payload; idempotent on payment id.
- **Rate limiting**: fixed-window per-IP on `validate-key`, `owner/register`, invite redeem, payment verify (`RateLimitFilter`).
- **CORS**: explicit origin allowlist, no credentials, no wildcards (`SecurityConfig.java:101-113`).
- **Secrets**: none tracked in git; service-account JSON gitignored; `.env.example` placeholders only; `ProductionConfigValidator` fails fast on localhost/missing prod config.
- **Passwords**: Firebase-managed; no password storage in MySQL (`password_hash` column unused/nullable).
- **Injection**: JPA parameterized queries throughout; no raw SQL concatenation found.
- **E2E safety**: helpers hard-refuse dev backend `:8090` and non-`gympro_it` databases.

## Risks / gaps for production

| Severity | Issue | Mitigation |
|---|---|---|
| ~~HIGH~~ RESOLVED | `backend/Dockerfile` + `frontend/vercel.json` added; image builds and runs (Temurin 25) |
| ~~HIGH~~ RESOLVED | `firebase.service-account-json` env supported; prod validator accepts either credential form |
| ~~MED~~ RESOLVED | Validator rejects TLS-disabled `DB_URL` in production profile |
| MED | Free-tier DB (Enzonic) = 1-day backups, no SLA, US region | Demo only; move to paid DB for real data |
| MED | Render free spins down (15 min) + ~1 min cold start; combined with DB sleep → minutes-long first hit | Acceptable for demo; paid tiers for launch |
| ~~MED~~ RESOLVED | Obsolete Firebase Hosting deploy jobs removed from `ci.yml` |
| LOW | In-memory rate limiter is per-instance | Fine at 1 instance; edge limiter when scaling |
| LOW | `MembershipExpiryScheduler` runs on every instance | Idempotent today; add ShedLock if multi-instance |
| LOW | No security headers (CSP etc.) beyond framework defaults | Add via `SecurityConfig` headers or CDN later |
| LOW | No centralized error tracking | Optional Sentry |
| LOW | `Admin.jsx` creates secondary Firebase app instances | Works; legacy pattern, low risk |
| INFO | Unsplash remote images in marketing pages | Privacy/perf note; self-host if desired |

## Production security blockers (must-fix before real users)
1. ~~Deploy artifacts~~ DONE — `backend/Dockerfile`, `frontend/vercel.json`.
2. ~~Verified-TLS `DB_URL`~~ ENFORCED — validator rejects disabled TLS in prod profile.
3. `CORS_ALLOWED_ORIGINS` = real frontend origin only (set at deploy time).
4. `PLATFORM_ADMIN_EMAILS` set to real vendor emails only (set at deploy time).
5. Demo DB contains **no** Fitness Den/real member data (procedural).
