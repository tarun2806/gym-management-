# Round 18 — Phase D: Platform Admin Activation Requests UI

**Status:** complete — frontend only. No backend/DB changes.

## 1. Files created / modified

**Created**
- `frontend/src/pages/platform/ActivationRequests.jsx`
- `frontend/src/pages/platform/__tests__/ActivationRequests.test.jsx` (24 tests)

**Modified**
- `frontend/src/App.jsx` — lazy import + `/platform/activation-requests` route
- `frontend/src/pages/platform/PlatformLayout.jsx` — "Activation Requests" nav item (after Contact Enquiries; all four items now separate)
- `frontend/src/lib/services/index.js` — 6 `platformService` methods
- `frontend/src/lib/enquiryMailto.js` — refactored into shared builder + new `buildActivationMailto()` (enquiry wording unchanged)

## 2. Route & navigation

`/platform/activation-requests` inside `PlatformLayout` (platformAdmin guard →
redirect `/`). Sidebar order: Overview, Organizations, Subscription Plans,
Activation Keys, Contact Enquiries, Activation Requests.

## 3. API integration (verified against Phase B/C backend source)

| Method | Endpoint |
|---|---|
| `activationRequestStats()` | `GET /api/platform/activation-requests/stats` |
| `activationRequests({status,q,page,size})` | `GET /api/platform/activation-requests` |
| `activationRequest(id)` | `GET /api/platform/activation-requests/{id}` |
| `updateActivationRequest(id,{status?,note?})` | `PATCH /{id}` |
| `markActivationRequestContacted(id)` | `POST /{id}/mark-contacted` |
| `issueActivationKey(id)` | `POST /{id}/issue-key` |

## 4. Features

- **Stats strip**: all 8 backend counts (total/new/contacted/under_review/
  approved/rejected/activation_key_issued/completed) — real DB values.
- **List**: search (name/org/email), 7-status filter, page-size 10/20/50,
  pagination, refresh, clear filters, loading/empty/error+retry.
- **Detail modal**: applicant/org/contact/message, notes, full event
  timeline, linked-key card (id/label/created_by/expires/redeemed/revoked —
  **no hash, no raw key**), `key_sent_*` timestamps when present.
- **Transitions** (mirror backend map, PATCH-safe only):
  NEW→Contacted/Under review/Rejected · Contacted→Under review/Approved/Rejected ·
  Under review→Approved/Rejected · Approved→Rejected.
  `ACTIVATION_KEY_ISSUED`/`COMPLETED` never offered; REJECTED/COMPLETED hide
  the action section entirely.
- **Mark as contacted**: NEW/CONTACTED only, two-step confirm.
- **Contact via Email**: `buildActivationMailto()` — activation-specific
  subject/body, encoded, no API call, hidden for terminal states, still
  available at KEY_ISSUED for manual key delivery.
- **Issue activation key**: APPROVED + no linked key only → confirm panel
  (email-bound, 14-day expiry, shown-once warnings) → one-time raw-key panel
  with copy-to-clipboard, intended email, expiry, "cannot be retrieved"
  warning. Busy-guarded; ambiguous failure → refreshes detail, never retries.

## 5. Raw-key security

- Raw key exists only in `issuedKey` component state for the issuance
  response — never localStorage/sessionStorage (test-asserted via Storage
  spy), never URL, never logged, never re-fetched.
- If the modal closes or page refreshes, the key is unrecoverable — stated
  in the UI.
- Detail/list endpoints expose key metadata only (backend guarantees no hash).

## 6. Test results — all real

`ActivationRequests.test.jsx`: **24/24** — stats, rows, search/filter params,
pagination, empty, error+retry, detail+events, transition buttons
(valid-only), note PATCH, terminal hiding, key-metadata-no-hash, APPROVED-only
issuance, confirm gate, one-time raw-key display, clipboard copy, no-storage
persistence, duplicate-click prevention, ambiguous-failure refresh (no retry,
no key shown), mailto no-API-call, mark-contacted confirm, nav item,
non-admin redirect.

Full suite: **179/179 Vitest (10 files)** · ESLint on touched files: clean ·
`vite build`: success (`ActivationRequests` chunk emitted).

## 7. Browser verification

Not performed — no live backend/auth session this phase (same limitation as
Phases C–E of Round 17).

## 8. Known limitations

- `key_sent_at`/`mark-key-sent` manual confirmation deferred to Phase E.
- Converted-enquiry backlink shows only via the enquiry side
  (`converted_request_id`); activation requests display "Converted from
  enquiry X" in internal notes (backend-set).
- No reissue flow for lost keys (by design — revoke + new request).
- Clipboard fallback shows manual-copy error if `navigator.clipboard` is
  unavailable (insecure contexts).

**No backend, database, production, git, or deployment changes. Stopping —
awaiting Phase E approval.**
