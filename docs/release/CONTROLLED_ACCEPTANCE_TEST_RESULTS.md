# GymPro — Controlled Acceptance Test Results (Round 15)

Date: 2026-12-05 · Environment: production endpoints (read-only probes only) · Verdict basis: executed evidence only.

## Verdict: **ACCEPTANCE TESTING BLOCKED**

Acceptance testing cannot proceed: the production backend is unreachable, no E2E credentials exist locally, and every authenticated workflow requires explicit owner approval plus the supervised org defined in §5 of the Round 15 brief. No production state was read or written beyond safe GET probes.

## 1. Environment availability (executed)

| Check | Command | Result | Status |
|---|---|---|---|
| Frontend reachable | `curl https://gympro-taupe.vercel.app/` | HTTP 200, ~4.7s | **Available** |
| Backend TCP | `nc -z gympro-backend-0owr.onrender.com 443` | open | Partial |
| Backend `/api/health` | `curl -m 90 …/api/health` | **timeout, 0 bytes, 90s** | **Unavailable** |
| Backend `/` and `/api/plans` | `curl -m 15` | timeout, 0 bytes | **Unavailable** |
| Firebase project | n/a | not probed (requires token) | Not verified |
| TiDB connectivity | indirect via backend | cannot verify while backend down | Not verified |
| E2E credentials | `env` scan for `E2E_*` | none set | **Unavailable** |

**Interpretation**: Render accepts TCP 443 but never returns an HTTP response on any path — consistent with the service being suspended, crashed at startup (e.g., Flyway/Hibernate blocked on unreachable TiDB), or stuck in a cold start exceeding 90s. Because even `/` and the public `/api/plans` time out, the app is not serving at all — this is not an auth or route problem.

**Operational note (P2 finding R15-1)**: since Phase 8, `/api/health` itself performs `SELECT 1`. If the DB connection hangs rather than refusing, the health probe can hang too — Render would see a timeout (correct fail behavior) but operators get no diagnostic body. Recommend confirming Hikari `connection-timeout` (~30s default) covers this; observed >90s hang suggests the stall may be earlier (startup/Flyway) or socket-level. Check Render logs before acceptance.

## 2. Executed checks (complete list)

Only safe read-only probes were run. Everything else is **prepared, not executed**.

| Test ID | Scope | Result |
|---|---|---|
| ENV-01 | Frontend availability | PASS (200) |
| ENV-02 | Backend availability | **FAIL/BLOCKED** — HTTP timeout all paths |
| ENV-03 | E2E credential presence | BLOCKED — none configured |
| CFG-01 | `PLATFORM_ADMIN_EMAILS` parsing (source) | Verified: comma-separated, case-insensitive match on **verified** Firebase token email; promotes on login, never demotes; env change needs Render update + redeploy; removing an email does **not** revoke an already-promoted admin (DB flag persists) |
| CFG-02 | Subscription seed state | Not verified — requires DB access; see proposed seeds in `OWNER_CONFIGURATION_ACTIONS.md` |
| CFG-03 | SMTP config | Not configured (dormant; `EmailService.isConfigured()` false → invite returns false, UI offers copy-link) |
| CFG-04 | Razorpay config | Not configured (dormant; checkout endpoints exist, keys unset) |

## 3. Prepared acceptance plan (pending approval + environment)

### 3.1 Proposed supervised org (fictional — DO NOT create without approval)

- Org: "Acceptance Test Gym" (slug `acceptance-test-gym`)
- Owner: `acceptance-owner@example.com`
- Org admin: `acceptance-admin@example.com`
- Branches: "Downtown" + "Uptown"; branch_manager per branch
- Trainer: `acceptance-trainer@example.com`; Staff: `acceptance-staff@example.com`
- Members: 2 fictional member records
- Platform admin: existing owner account (no new platform admin needed)

### 3.2 Test cases ready to execute (from `ROLE_BASED_ACCEPTANCE_TEST_PLAN.md`)

All 7 role checklists + 15 negative security tests (N1–N15) are defined and mapped to automated suites (`OperationsTest`, `DataIntegrityTest`, `CrossTenantReferenceTest`, `ReliabilityTest`, `InfrastructureReliabilityTest`, `MemberControllerAuthzTest`, `ControllerBranchIsolationTest`, `AdminRoleEscalationTest`, `OrgLeaveTest`, `MemberSelfControllerTest`, `PublicApiSecurityTest`, `RepositoryIsolationTest`) and authenticated Playwright specs (`roles-admin-bm`, `crud`, `journeys`, `auth-security`).

Execution requires: backend healthy + `E2E_API_BASE_URL` pointed at an authorized environment + `E2E_*` credentials + owner approval for record creation.

## 4. Defects / findings this round

| ID | Sev | Finding | Status |
|---|---|---|---|
| R15-1 | P2 | Production backend not serving HTTP (all paths timeout >90s, TCP open) | **OPEN — owner must check Render dashboard/logs** |
| R15-2 | P2 | Health endpoint depends on DB query; hang behavior under DB outage unverified at runtime | Open — verify timeouts in staging |
| R15-3 | P3 | No E2E credentials/env configured locally | Open — owner action |

No code defects found (no code changed this round).

## 5. Unblocking checklist (owner actions — see `OWNER_CONFIGURATION_ACTIONS.md`)

1. Restore/verify backend on Render (check service status + logs; likely cold start, crash, or suspended instance).
2. Approve supervised acceptance org + participant accounts.
3. Provide/set `E2E_*` env vars for authenticated Playwright (or approve manual walkthrough).
4. Configure SMTP / Razorpay only if those flows are in acceptance scope.
5. Confirm subscription plan seeds (proposal provided, not inserted).

## 6. Verdict detail

**ACCEPTANCE TESTING BLOCKED** — not FAILED (no defect proven in application logic), not PASSED (no authenticated workflow executed). The single hard blocker is backend availability; secondary blockers are credentials and approvals.
