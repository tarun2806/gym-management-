# Payment Workflows — Phase 5H

## Architecture (verified)

- **Records layer** (active): `PaymentController` `/api/payments*`, `InvoiceController` `/api/invoices*`, `ExpenseController` `/api/expenses*`, `PayrollController` `/api/payroll*` — manual/offline payment recording, status transitions, org/branch scoped.
- **Gateway layer** (dormant): `PaymentGatewayController` `/api/payments/gateway/create-order|verify|webhook` — Razorpay Java SDK; webhook HMAC-SHA256 signature verification; checkout verify is server-side (frontend success ≠ proof).
- **Subscription billing**: `SubscriptionController` `/api/subscription/checkout|verify` — same dormant state.

## Status model

Payments/invoices/expenses/payroll rows carry `status` fields with `/{id}/status` transition endpoints. Failed payments: status can be marked failed; no automated retry/dunning.

## Security posture

- No PAN/CVV/card storage anywhere (verified — no such fields in entities).
- Webhook rejects missing/invalid signatures.
- Gateway endpoints no-op gracefully when `RAZORPAY_KEY_ID`/`SECRET`/`WEBHOOK_SECRET` blank.

## Blocked on owner decisions

1. Razorpay account + keys (test vs live mode) — **explicit approval required** before activation.
2. Webhook URL registration on Razorpay dashboard pointing to `/api/payments/gateway/webhook`.
3. Refund policy (manual vs gateway-initiated).
4. Subscription pricing/renewal rules — see SUBSCRIPTION_WORKFLOWS proposal.

## Verified working without gateway

Staff can record offline payments (cash/UPI) against members/invoices — this is the production-usable path today.
