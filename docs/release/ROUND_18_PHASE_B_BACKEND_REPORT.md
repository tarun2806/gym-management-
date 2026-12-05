# Round 18 — Phase B: Backend Activation Request Administration

**Status:** complete — backend only, no schema changes, no key issuance, no frontend.

## 1. Files created / modified

**Created**
- `backend/src/main/java/com/gympro/api/onboarding/ActivationRequestAdminService.java`
- `backend/src/main/java/com/gympro/api/onboarding/PlatformActivationRequestController.java`
- `backend/src/test/java/com/gympro/api/onboarding/ActivationRequestAdminServiceTest.java` (11 tests)

**Modified**
- `backend/src/test/java/com/gympro/api/PlatformAdminAccessTest.java` — +2 tests (non-admin 403 ×5 endpoints, unauthenticated 401); refactored shared `OrgContextService` into helper

No production files, no migrations, no entity changes.

## 2. Implemented endpoints (`/api/platform/activation-requests`, all `requirePlatformAdmin()`)

| Method | Path | Behavior |
|---|---|---|
| GET | `/` | `?status&q&page&size` → paginated ACTIVATION-only summaries |
| GET | `/stats` | real DB counts: total, new, contacted, under_review, approved, activation_key_issued, rejected, completed |
| GET | `/{id}` | detail + notes + full event history + linked-key metadata |
| PATCH | `/{id}` | `{status?, note?}` — validated transitions + note append |
| POST | `/{id}/mark-contacted` | manual-contact confirmation → CONTACTED + `contacted_at` |

Cross-kind isolation: every lookup filters `kind = ACTIVATION`; an ENQUIRY id → 404.

## 3. Status-transition matrix (enforced)

PATCH-accepted targets: `CONTACTED, UNDER_REVIEW, APPROVED, REJECTED` only.
`ACTIVATION_KEY_ISSUED` and `COMPLETED` are hard-rejected even when the lifecycle
map would allow them (e.g. APPROVED→KEY_ISSUED) — issuance is reserved for the
Phase C dedicated endpoint; completion only via the redemption hook.
Valid chains: `NEW→{CONTACTED,UNDER_REVIEW,REJECTED}`,
`CONTACTED→{UNDER_REVIEW,APPROVED,REJECTED}`, `UNDER_REVIEW→{APPROVED,REJECTED}`,
`APPROVED→REJECTED`. `REJECTED`/`COMPLETED`/`ACTIVATION_KEY_ISSUED` terminal for admin.
mark-contacted follows `canTransitionTo(CONTACTED, ACTIVATION)`; already-CONTACTED
is a no-op confirmation event. Status filter param rejects enquiry-only statuses (400).

## 4. Authorization & audit

- Controller duplicates the proven `PlatformEnquiryController` pattern:
  `orgContext.principal()` + DB `User.isPlatformAdmin` → 401 unauthenticated, 403 non-admin.
- Security chain (`anyRequest().authenticated()`) covers the new paths automatically.
- Every mutation records an `OnboardingRequestEvent` (type, prev/new status,
  admin uid, timestamp, description); notes stamped `[ts admin:uid]`.
- Detail exposes `key` metadata (id/label/timestamps/redeemed_by) — **never**
  `key_hash` or raw key (test-asserted).

## 5. Test results

- `ActivationRequestAdminServiceTest`: **11/11** — detail+key-metadata-no-hash,
  cross-kind 404, valid transitions, KEY_ISSUED/COMPLETED/INTERESTED rejection,
  REJECTED terminal, note stamping, mark-contacted (transition/no-op/UNDER_REVIEW 409),
  kind-scoped list+stats, empty-update 400.
- `PlatformAdminAccessTest`: **7/7** — incl. new non-admin 403 (all 5 endpoints)
  and unauthenticated 401.
- Full `mvn test`: **all green, 0 failures/errors** (310 report entries incl.
  prior runs; suite grew from 259 → 272 tests).

## 6. Build

`mvn test` compiles cleanly; no lint step for backend beyond compiler.

## 7. Known limitations

- `key_sent_at`/`key_sent_by` remain unused until Phase C issuance + a
  mark-key-sent endpoint.
- Linked-key metadata returns `null` when no key issued (expected).
- No list-level key-status column yet (frontend Phase D can use detail view).
- Stats keys are snake_case status names — frontend must map (e.g.
  `activation_key_issued`).

## 8. Phase C prerequisites

- V14 migration (`owner_activation_keys.intended_email` +
  `onboarding_request_id`) — requires separate approval before implementation.
- `issue-key` endpoint design per `ACTIVATION_REQUEST_ADMIN_WORKFLOW.md` §5:
  APPROVED-only, creates bound key, sets `activation_key_id`/`key_sent_*`,
  transitions to ACTIVATION_KEY_ISSUED, returns raw key once.
- `mark-key-sent` endpoint for the manual email confirmation.
- Redemption hook (`findByActivationKeyId` → COMPLETED) + email-bound check —
  per Phase A design; confirm scope split before starting.
