# Round 18 — Phase E: Manual Activation-Key Email Delivery

**Status:** complete — backend endpoint added (no schema change), frontend delivery workflow. Local/test verified only.

## 1. Files changed

**Backend**
- `onboarding/ActivationRequestAdminService.java` — `markKeySent()`
- `onboarding/PlatformActivationRequestController.java` — `POST /{id}/mark-key-sent`

**Frontend**
- `lib/enquiryMailto.js` — new `buildKeyDeliveryMailto(d, issued)` export
- `lib/services/index.js` — `markActivationKeySent(id)`
- `pages/platform/ActivationRequests.jsx` — "Key delivery" block
- `pages/platform/__tests__/ActivationRequests.test.jsx` — +9 tests (33 total)

**Tests (backend)**
- `ActivationRequestAdminServiceTest` — +3 mark-key-sent tests (17 total)
- `PlatformAdminAccessTest` — mark-key-sent added to non-admin 403 list

**Docs**: this file + `docs/README.md`.

## 2. Email preparation

"**Prepare Activation Email**" appears in the Key delivery block only while
the one-time `issuedKey` response is in memory. `buildKeyDeliveryMailto`
produces a `mailto:` to the intended email with subject "Your GymPro
Activation Key" and a body containing: applicant name, org name, the raw
key, expiry date, email-binding instructions ("exclusively linked to",
"verified email account", "redeemed once"), 5-step redemption instructions
including the email-verification requirement, and GymPro sign-off. All
fields URL-encoded; missing name/org degrade to "there"/"your gym"; no
sender details invented. Enquiry `buildMailto` unchanged (tests re-verify).

## 3. Raw-key security

Unchanged from Phase D: key lives only in `issuedKey` state — never storage,
URL, logs, analytics, or any API response. The delivery draft embeds it only
in the `mailto:` href. If the modal closes/page refreshes, the key is
unrecoverable — the UI says so explicitly and offers no reissue.

## 4. Mark-key-sent API contract

`POST /api/platform/activation-requests/{id}/mark-key-sent` —
`requirePlatformAdmin()`, empty body.

- 404 unless `kind=ACTIVATION`; 409 unless status `ACTIVATION_KEY_ISSUED`;
  409 if no `activation_key_id` linked; 409 if `key_sent_at` already set.
- Sets `key_sent_at`/`key_sent_by` from **server-side** timestamp +
  authenticated admin uid — client supplies nothing.
- Audit event `KEY_SENT` (prev=new=`ACTIVATION_KEY_ISSUED`, actor=admin).
- Response = standard detail view; status stays `ACTIVATION_KEY_ISSUED`;
  never returns raw key or hash.

## 5. Confirmation behavior

Two-step inline confirm: "I confirm that I have personally sent the
activation key to the applicant." + "This only records the delivery — it
does not send any email." Only the confirm click calls the endpoint.
Opening the mailto draft and clicking Copy call nothing (test-verified).
On success the block shows "Marked sent {timestamp} by {admin}" and the
action disappears; detail + list + stats refresh.

## 6. Audit

`KEY_SENT` event per successful mark; duplicate → 409 (no event).

## 7–8. Test results — all real

- Backend `ActivationRequestAdminServiceTest`: **17/17** (success stamps
  ts+admin+event, status unchanged; wrong-status/no-key/duplicate → 409;
  ENQUIRY → 404; no key material in response).
- `PlatformAdminAccessTest`: **7/7** (non-admin 403 incl. mark-key-sent).
- **Full `mvn clean test`: 287 tests, 0 failures.**
- `ActivationRequests.test.jsx`: **33/33** — delivery-mailto content/
  encoding/degradation, prepare-email gated on one-time key, mailto/copy
  call no API, confirm-gated mark-sent, timestamp display + action hidden,
  duplicate prevention, backend error, already-sent/wrong-status hiding,
  COMPLETED hides delivery UI.
- Full Vitest: **188/188** (10 files).

## 9. Lint & build

ESLint clean (removed one unused var). `vite build` success.

## 10. Browser verification

Not performed — no live backend/auth session.

## 11. Known limitations

- Requests reopened after issuance (no `issuedKey` in memory) show
  "key cannot be retrieved" + mark-sent still available — correct but the
  admin can't prepare the email draft without the key; reissue unsupported.
- `key_sent_*` remains honor-system (same as enquiry mark-contacted).
- mark-key-sent does not verify the admin actually emailed — by design.

**No production, migration, SMTP, billing, git, or deployment changes.
Stopping — awaiting Phase F approval.**
