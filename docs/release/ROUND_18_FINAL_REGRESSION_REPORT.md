# Round 18 — Final Regression Report: Activation Request Administration

**Verdict: CONDITIONAL PASS**

All Round 18 phases (A–E) verified end-to-end on isolated local/test
infrastructure. No production contact at any point.

## 1. Architecture (as built)

```
Public /contact form (kind=ACTIVATION) ─┐
Enquiry INTERESTED → convert ───────────┴─▶ onboarding_requests (kind=ACTIVATION)
                                                 │  /platform/activation-requests (admin)
                              review → notes → mark-contacted → APPROVED/REJECTED
                                                 │  POST /{id}/issue-key (APPROVED only,
                                                 │   row-locked, email-bound, raw key once)
                                                 ▼
                              admin: Prepare Activation Email (mailto) → personally sends
                                                 │  POST /{id}/mark-key-sent (confirm-gated)
                                                 ▼
                              applicant redeems at /register (verified email must match
                              intended_email; legacy NULL keys unchanged)
                                                 │  atomic: redeem + org + owner + branch
                                                 │   + trial + request → COMPLETED + event
```

## 2. API contracts (all `requirePlatformAdmin()` unless noted)

| Endpoint | Phase | Notes |
|---|---|---|
| `GET /api/platform/activation-requests` | B | `?status&q&page&size`, ACTIVATION-only |
| `GET .../stats` | B | 8 real DB counts |
| `GET .../{id}` | B | detail + events + key metadata (no hash/raw) |
| `PATCH .../{id}` | B | `{status?,note?}` — KEY_ISSUED/COMPLETED unreachable |
| `POST .../{id}/mark-contacted` | B | NEW/CONTACTED lifecycle rules |
| `POST .../{id}/issue-key` | C | APPROVED-only, `SELECT…FOR UPDATE`, 14d, bound email |
| `POST .../{id}/mark-key-sent` | E | KEY_ISSUED + linked key + unsent only |

Public surface unchanged: `POST /api/onboarding-requests` (kind-aware),
`POST /api/owner/validate-key` (+`email_bound` flag), `POST /api/owner/register`.

## 3. Lifecycle

`NEW → CONTACTED/UNDER_REVIEW → APPROVED → ACTIVATION_KEY_ISSUED → COMPLETED`,
`REJECTED` terminal. PATCH-settable: CONTACTED/UNDER_REVIEW/APPROVED/REJECTED.
KEY_ISSUED only via issue-key; COMPLETED only via redemption hook.

## 4. V14 migration

`owner_activation_keys.intended_email VARCHAR(160) NULL` — single ALTER,
TiDB-safe, verified on `gympro_it` (schema v14, checksums valid, existing
keys preserved, legacy NULL = any-email redemption).

## 5. Security verification

- **Auth**: live smoke — all 7 admin endpoints → 401 unauthenticated;
  non-admin → 403 (unit-tested ×6 endpoints). Backend `requirePlatformAdmin()`
  authoritative; frontend guard cosmetic.
- **Cross-kind**: ENQUIRY id → 404 on every activation endpoint (tested).
- **Email binding**: verified-token email + DB `email_verified` + normalized
  compare; mismatch/unverified/missing → 403 generic (no email leak);
  validate-key exposes only `email_bound` boolean; anonymous bound-key
  validation allowed but redemption fails closed.
- **Raw key**: returned once in issue response; SHA-256 only persisted;
  never in logs/events/detail/list; frontend keeps it in memory only
  (storage-write test-verified); ambiguous failure → refresh, no retry.
- **Concurrency**: `findByIdForUpdate` pessimistic lock on issuance;
  atomic `redeem()` UPDATE…WHERE guards double-redemption; duplicate
  mark-key-sent → 409; all mutations transactional.
- **PII**: no raw keys, tokens, or full payloads logged; notes/events
  admin-only.

## 6. Atomic redemption (verified in `OwnerRegistrationController.register`)

Single `@Transactional`: principal → requireKey (hash/expiry/revoke/redeemed)
→ `enforceEmailBinding` → org_name/branch validation → slug check → atomic
`redeem()` → org + `org_owner` membership + branch + trial →
`findByActivationKeyId` → request `COMPLETED` + `COMPLETED` event → audit log.
Any failure rolls back all. ENQUIRY-kind or non-KEY_ISSUED requests untouched.

## 7. Test evidence

| Suite | Result |
|---|---|
| `mvn clean test` (backend) | **287/287 PASS** — incl. ActivationRequestAdminServiceTest 17, OwnerRegistrationTest 18, PlatformAdminAccessTest 7, PublicApiSecurityTest 7/7 on `gympro_it` v14 |
| Vitest (frontend) | **188/188 PASS** (10 files) — ActivationRequests 33, Enquiries 21 |
| ESLint (touched files) | clean |
| `vite build` | success |
| Live endpoint smoke (local :8091) | all 7 admin endpoints 401 unauth; validate-key 404 bad key |
| Flyway on `gympro_it` | V1–V14 validated, schema v14 |
| Playwright / Firestore emulator | **SKIPPED** — no e2e credentials/stack; no rules changes this round |

## 8. Defects found & fixed during Round 18

- Stale IDE `.class` files caused phantom compile errors → `mvn clean` (env issue, not code).
- Frontend test bugs: text split by `<strong>`, `userEvent.setup()` clipboard
  override ordering, duplicate "Marked sent" render (removed redundant one).
- No functional defects found in shipped code.

## 9. Known limitations / unresolved issues

| # | Issue | Severity |
|---|---|---|
| 1 | `key_sent_*` is honor-system — no delivery proof (same as enquiry mark-contacted) | Low (accepted design) |
| 2 | Lost one-time key → no reissue; must revoke + new request (by design) | Low |
| 3 | Bound-key redemption requires Firebase `email_verified` — applicants must verify email first; UX depends on frontend surfacing this | Medium (ops/UX) |
| 4 | No browser/e2e verification — admin flow tested via unit/integration only | Medium |
| 5 | `PLATFORM_ADMIN_EMAILS` allow-list + SMTP still pending owner action | Medium (ops) |
| 6 | Prod still at V11; V12/V13/V14 + plan seeding pending deploy approval | High (release prerequisite, not a defect) |
| 7 | Activation-request admin APIs for the *other* onboarding track remain separate scope | Info |

## 10. Production prerequisites

1. Commit + deploy backend → Flyway applies V12 (corrected), V13, V14.
2. `SPRING_PROFILES_ACTIVE=production` on Render.
3. Post-deploy: seed `subscription_plans` (empty in prod).
4. Configure `PLATFORM_ADMIN_EMAILS` for admin bootstrap.
5. Optional: relocate prod creds out of local `backend/.env` (guard already
   prevents accidental use).
6. Manual key delivery remains email-client-based — no SMTP required.

## 11. Round 18 scope confirmation

Phases A (design) → B (admin APIs) → C (V14 + issuance + binding + completion
hook) → D (admin UI) → E (manual delivery) → F (this audit). No commits,
pushes, deploys, production connections, or migrations outside local/test DBs
at any point.
