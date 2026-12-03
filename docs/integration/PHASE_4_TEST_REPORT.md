# Phase 4 Test Report

## Executed test suites (all real, this session)

| Suite | Command | Result |
|---|---|---|
| Backend unit+integration | `cd backend && mvn test` | **108/108 PASS**, BUILD SUCCESS (30.7s) |
| Frontend unit | `cd frontend && npx vitest run` | **113/113 PASS** (6 files, 5.1s) |
| Frontend lint | `npm run lint` | 0 errors, 51 pre-existing warnings |
| Frontend build | `npm run build` | PASS (~10.7s) |

Backend suite includes: `FirebaseAuthProviderTest` (9), `PublicApiSecurityTest` (5),
`ControllerBranchIsolationTest` (21), `RepositoryIsolationTest` (2),
`MemberControllerAuthzTest` (6), `AdminRoleEscalationTest` (5),
`OrgContextServiceTest` (8), `SubscriptionEnforcementTest` (4),
`SubscriptionServiceTest` (9), `OwnerRegistrationTest` (9),
`MemberInvitationTest` (11), `MemberSelfControllerTest` (11),
`EmailVerificationSyncTest` (8).

Test run confirms: Flyway V8 validated on `gympro_it`, Hibernate `validate` passed,
Firebase provider initialized, MySQL 8.4 connectivity OK.

## Live production probes (curl — verified)

| Probe | Result |
|---|---|
| `GET /api/health` | 200 `{"status":"ok"}` |
| `GET /api/members` (no token) | 401 |
| `GET /api/members` (`Bearer invalid.token.here`) | 401 |
| `GET /api/members` (`Bearer` malformed) | 401 |
| `GET /api/subscription/plans` (public) | 200 `[]` |
| CORS preflight, Vercel origin | 200 + exact origin echo |
| CORS, foreign origin | 403 |
| Frontend `gympro-taupe-ten.vercel.app/` | 200 |
| Frontend deep route `/members` | 200 (SPA rewrite works) |

## Playwright E2E

Configured (`frontend/playwright.config.js`) and previously executed: **67/67 PASS**
against isolated stack (Vite :5174 → Spring :8091 → MySQL `gympro_it`), covering all
7 roles, auth, authorization, CRUD, responsive, routing, mobile. Not re-run this phase
(production E2E would need test credentials; local suite already green).

## Not tested (requires owner/browser)

- Real Firebase Email/Password login on production domain
- Authenticated CRUD through deployed stack
- Invite email delivery (SMTP not configured)
- Razorpay checkout (keys not configured)
- Browser console/UX pass on mobile

## Bugs found

None requiring code fixes. Configuration gaps documented in KNOWN_INTEGRATION_ISSUES.md.
