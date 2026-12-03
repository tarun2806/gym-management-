# Authentication Verification — Phase 4B

## Architecture (verified in source)

- **Frontend**: Firebase JS SDK (`src/lib/firebase.js`) — Email/Password auth; `AuthContext` manages session; `api()` attaches `Authorization: Bearer <idToken>` to every call.
- **Backend**: `FirebaseTokenFilter` verifies ID tokens via Firebase Admin SDK on every `/api/**` request (except public matchers); syncs email/verification to MySQL; loads org memberships.
- **Credential chain**: `FIREBASE_SERVICE_ACCOUNT_JSON` (Render) → `FIREBASE_SERVICE_ACCOUNT_PATH` (local) → ADC. Production fails fast if absent.

## Verified results

### Live production probes (curl, no secrets)

| Test | Expected | Actual |
|---|---|---|
| No `Authorization` header → `/api/members` | 401 | **401** ✅ |
| `Bearer invalid.token.here` | 401 | **401** ✅ |
| `Bearer` (empty/malformed) | 401 | **401** ✅ |
| Valid public endpoint `/api/health` | 200 | **200** ✅ |
| Public `/api/subscription/plans` | 200 | **200** (`[]` — empty, see issues) |
| CORS preflight, allowed origin | 200 + origin echo | **200** ✅ |
| CORS, disallowed origin | reject | **403** ✅ |

### Unit/integration coverage (executed)

- `FirebaseAuthProviderTest` 9/9: missing/unreadable file, invalid JSON, precedence, prod fail-fast, null/blank/garbage token rejection.
- `PublicApiSecurityTest` 5/5: public endpoints open, protected endpoints closed.
- `EmailVerificationSyncTest` 8/8: Firebase email/verification sync into MySQL.
- Full backend suite: **108/108 PASS**.
- Frontend Vitest: **113/113 PASS** (includes AuthContext tests).

### Token expiry / revocation

- Expiry: enforced by Firebase Admin SDK `verifyIdToken` (exp claim) — invalid/expired → null → 401. Covered by SDK contract; no dedicated expired-token fixture test exists (real tokens can't be forged in unit tests).
- Revocation (`checkRevoked=true`): **not enabled** — documented limitation; tokens live ~1h. Revisit if immediate global logout is required.

### Logout / session expiry

- Frontend `AuthContext` clears Firebase session + localStorage org scope on logout; API 401s trigger redirect to login (verified in prior E2E: 67/67 Playwright against isolated env).

## Requires your browser (not verifiable by me)

- Real Email/Password login round-trip on `gympro-taupe-ten.vercel.app`
- Token refresh behavior during long sessions
- Logout UX

## Verdict

**Verified working** at the API layer. No auth bypass found; fail-closed in production.
