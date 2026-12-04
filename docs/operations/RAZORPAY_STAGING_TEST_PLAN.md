# Razorpay Staging Test Plan

Test mode only. Requires `RAZORPAY_KEY_ID` / `RAZORPAY_KEY_SECRET` /
`RAZORPAY_WEBHOOK_SECRET` set to **test** values on the staging backend.
No real payments, no production keys, no production records.

## Environment prerequisites

- Staging backend + staging DB + staging Firebase accounts
  (see `PLAYWRIGHT_STAGING_SETUP.md`).
- Razorpay dashboard in **Test Mode**; webhook endpoint pointed at the
  staging backend `/api/payments/gateway/webhook` with the test webhook
  secret.

## Test matrix

| # | Scenario | Expected | Coverage |
|---|---|---|---|
| 1 | Valid checkout → signature verify | Payment recorded once, status `success` | Manual/API |
| 2 | Tampered signature | Rejected, no record | API test |
| 3 | Amount mismatch vs plan price | Rejected server-side | API test |
| 4 | Invalid currency | Rejected | API test |
| 5 | Duplicate webhook event | Idempotent — `razorpay_payment_id` lookup, no dup | API test |
| 6 | Repeated `idempotency_key`, same payload | Replays stored payment | Phase 6 tests |
| 7 | Same key, different payload | 409 conflict | Phase 6 tests |
| 8 | Concurrent duplicate create | One row wins; loser replays | Phase 6 tests |
| 9 | Payment for member of another org | 403/404 — org validation | Phase 5/6 tests |
| 10 | Status transition attempts (e.g. failed→success via client) | Whitelist rejects | Phase 5 tests |
| 11 | Failed/cancelled payment | Status `failed`; no member activation side-effects | Manual |
| 12 | Refund | Explicit `refunded` status, auditable | Manual |

## Automated coverage already in repo

- `Phase5OperationsTest`, `Phase6ReliabilityTest` cover idempotency,
  payload-mismatch 409, member↔org validation, status whitelist.
- Razorpay signature/webhook paths are unit-covered; **live test-mode
  e2e is BLOCKED** until test keys are provided [OWNER].

## Execution notes

- Frontend checkout redirect is never treated as proof — backend verifies
  signature before trusting.
- Keys stay server-side; never expose `key-secret`/`webhook-secret` to
  the client bundle.
- Record results in `STAGING_ACCEPTANCE_CHECKLIST.md`.
