# Activation Request Administration — Architecture & Design (Round 18, Phase A)

**Status:** design only — no code, schema, or migration changes made.

## 1. Existing architecture inventory

### Backend (all verified in source)

| Component | State |
|---|---|
| `onboarding_requests` + `onboarding_request_events` (V13) | Exists; `kind` ∈ {ACTIVATION, ENQUIRY}; columns already include `activation_key_id` (FK→`owner_activation_keys`), `key_sent_at`, `key_sent_by`, `converted_request_id`, `converted_at` |
| `OnboardingRequestStatus` | Full ACTIVATION chain exists: `NEW→CONTACTED/UNDER_REVIEW→APPROVED→ACTIVATION_KEY_ISSUED→COMPLETED`, `REJECTED` terminal; `KEY_ISSUABLE={APPROVED}`; `canComplete()` only from `ACTIVATION_KEY_ISSUED`; per-kind transition maps already enforced |
| `OnboardingRequestRepository.findByActivationKeyId` | **Exists but has zero callers** — redemption→completion hook was never wired |
| `OnboardingRequestService.submit` | Public intake, kind-aware dedupe, transactional — complete |
| `EnquiryAdminService` + `PlatformEnquiryController` | Complete reference implementation for kind=ENQUIRY admin ops (list/stats/detail/PATCH/mark-contacted/convert) — the exact pattern to mirror for ACTIVATION |
| `PlatformAdminController.createKey` | Issues raw `gympro_own_*` key (SHA-256 stored), 14-day TTL, `label` only, returns raw once. **No `intended_email`, no request linkage** |
| `listKeys`/`revoke` | Key metadata list + revoke; redeemed keys can't be revoked |
| `OwnerRegistrationController` | `/validate-key` + `/register`: validates hash, expiry, revocation, prior redemption; atomically redeems (`redeem()` returns 0 on race); provisions org + `org_owner` membership + initial branch + trial subscription in one transaction. **Does not touch onboarding_requests** |
| `OwnerActivationKey` entity / V5 table | `id, key_hash, label, created_by, expires_at, redeemed_by, redeemed_at, revoked_at, created_at`. **No `intended_email`** |
| `requirePlatformAdmin()` | `OrgContextService.principal()` + `User.isPlatformAdmin` DB check — reused everywhere |
| Rate limiting | `RateLimitFilter`: onboarding submissions 5/hr/IP; auth traffic 20/min |

### Frontend (verified)

- `PlatformLayout` NAV + guard (`user.platformAdmin` → else redirect `/`)
- `ActivationKeys.jsx` — standalone key list/generate/revoke page (no request linkage)
- `Enquiries.jsx` — complete reference: stats strip, search/filter/pagination, detail modal, transition buttons, notes, mailto, mark-contacted confirm, convert confirm
- `platformService` — enquiry methods added in Phase D; key methods exist

## 2. Current capabilities vs. missing

**Already works:** public ACTIVATION submission (kind=ACTIVATION default),
enquiry→activation conversion, per-kind status machine, key generation/
validation/redemption/provisioning, audit events, admin auth.

**Missing:**

1. **Admin UI + APIs for ACTIVATION-kind requests** — nothing lists or manages them today.
2. **Request-scoped key issuance** — `createKey` is detached from requests; no
   `APPROVED→ACTIVATION_KEY_ISSUED` transition, no `activation_key_id` /
   `key_sent_*` population.
3. **Email-bound keys (`intended_email`)** — decision D1 approved but never
   implemented; redemption currently accepts any verified email.
4. **Redemption completion hook** — `findByActivationKeyId` unused; redeemed
   requests never reach `COMPLETED`.
5. **Manual "key sent" confirmation** — `key_sent_at`/`key_sent_by` columns
   exist unused (parity with enquiry mark-contacted).

## 3. Proposed workflow

```
ENQUIRY INTERESTED ──convert──▶ ACTIVATION request (NEW)
Public form kind=ACTIVATION ──▶ ACTIVATION request (NEW)
        │
        ▼  /platform/activation-requests (admin review, notes, mailto,
        │   mark-contacted, transitions NEW→…→APPROVED / REJECTED)
        ▼
APPROVED ──POST .../{id}/issue-key──▶ key created (intended_email=applicant
        │                            email, 14d TTL, hash-only) + request
        │                            → ACTIVATION_KEY_ISSUED + key_sent_*
        ▼  admin manually emails key (mailto draft w/ raw key shown once)
Applicant redeems at /register (verified email must equal intended_email
        │   for bound keys; legacy NULL-intended keys unchanged)
        ▼  atomic: redeem + org + owner + branch + trial
Request → COMPLETED via findByActivationKeyId hook (auto, in same tx)
```

## 4. Status transition matrix (ACTIVATION kind — no changes needed)

| From | Allowed via PATCH | Notes |
|---|---|---|
| NEW | CONTACTED, UNDER_REVIEW, REJECTED | mark-contacted endpoint also sets `contacted_at` |
| CONTACTED | UNDER_REVIEW, APPROVED, REJECTED | |
| UNDER_REVIEW | APPROVED, REJECTED | |
| APPROVED | ACTIVATION_KEY_ISSUED (via issue-key only), REJECTED | bare `ACTIVATION_KEY_ISSUED` PATCH must be **rejected by service** — key issuance is not a plain status change |
| ACTIVATION_KEY_ISSUED | — (terminal for admin) | only redemption hook → COMPLETED |
| REJECTED / COMPLETED | — terminal | |

**Design note:** `EnquiryAdminService.update`-equivalent for ACTIVATION must
exclude `ACTIVATION_KEY_ISSUED` and `COMPLETED` from PATCH-accepted targets —
issuance goes through the dedicated endpoint, completion through redemption.

## 5. API contracts (proposed — all `requirePlatformAdmin()`)

New controller `PlatformActivationRequestController` at `/api/platform/activation-requests`, backed by a new `ActivationRequestAdminService` mirroring `EnquiryAdminService` with `kind=ACTIVATION`:

| Method | Path | Body | Response | Notes |
|---|---|---|---|---|
| GET | `/api/platform/activation-requests` | — `?status&q&page&size` | `{items,total,page,size,total_pages}` | summaries only, no key material |
| GET | `/api/platform/activation-requests/stats` | — | counts per status | real DB counts |
| GET | `/api/platform/activation-requests/{id}` | — | detail + events + linked key metadata (`id, label, expires_at, redeemed_at` — **never hash/raw**) | 404 for ENQUIRY-kind ids |
| PATCH | `/api/platform/activation-requests/{id}` | `{status?, note?}` | detail | status targets restricted per §4; notes stamped |
| POST | `/{id}/mark-contacted` | — | detail | NEW/CONTACTED/UNDER_REVIEW→CONTACTED + `contacted_at` + event (reuse transition rules) |
| POST | `/{id}/issue-key` | `{}` or `{ttl_days?≤30}` | `{key (raw, once), key_id, expires_at, request}` | **only from APPROVED**; creates `OwnerActivationKey` with `intended_email=request.email`, `activation_key_id` link, `key_sent_at/by` set, event `KEY_ISSUED`; idempotent-ish: second call → 409 (status no longer APPROVED) |
| POST | `/{id}/mark-key-sent` | — | detail | manual confirmation admin emailed the key → `key_sent_at/by` + event (only from ACTIVATION_KEY_ISSUED) |

Existing endpoints unchanged: `POST /api/platform/activation-keys` stays for
manual/off-request keys; bound issuance is request-scoped only.

## 6. Database impact — one migration required

**V14 (proposed, NOT created):**

```sql
ALTER TABLE owner_activation_keys
    ADD COLUMN intended_email VARCHAR(160) NULL,
    ADD COLUMN onboarding_request_id VARCHAR(36) NULL,
    ADD KEY idx_key_intended (intended_email);
```

- `intended_email` nullable → legacy keys keep current any-email redemption.
- `onboarding_request_id` gives key→request reverse lookup (request→key FK
  already exists in V13); optional but cheap and aids audit/revocation UI.
- No changes to `onboarding_requests` — all needed columns exist.
- TiDB-safe: split ALTERs per the V12 lesson.

## 7. Security design

- All new endpoints behind `requirePlatformAdmin()`; public surface unchanged.
- Raw key returned **once** in issue-key response; only SHA-256 persisted;
  never logged (existing `audit()` logs key id only — keep that).
- Bound-key redemption: `register`/`validate-key` must compare
  `key.intended_email` to the caller's **verified** Firebase email
  (case-insensitive); mismatch → 403 with safe message. `intended_email=NULL`
  → legacy behavior.
- `validate-key` response should indicate `email_bound: true/false` so the
  registration UI can warn before submit (no key material exposed).
- One-time use via existing atomic `redeem()`; expiry/revocation unchanged.
- Completion hook runs inside the register transaction → request COMPLETED +
  event atomically with provisioning; failure rolls back all.
- PATCH cannot reach `ACTIVATION_KEY_ISSUED`/`COMPLETED`; issue-key cannot run
  from non-APPROVED; convert already terminal-guards.

## 8. Frontend design — `/platform/activation-requests`

New `ActivationRequests.jsx` + route + NAV item, cloning the Enquiries page
structure (proven pattern):

- Stats strip: total/new/contacted/under_review/approved/key_issued/completed/rejected
- Filters: status select + search + pagination + refresh + clear
- Row: applicant, org, email/phone, city, branches, status badge, submitted
- Detail modal: full applicant data, message, notes, event timeline, linked
  key card (id/label/expiry/redeemed — no secrets), actions:
  - **Contact via Email** (mailto, same `enquiryMailto` builder — generalize name)
  - **Mark as contacted** (confirm → endpoint)
  - Transition buttons per §4 matrix (Mark Reviewed→Under Review etc.)
  - **Approve / Reject** (consequential → confirm dialog)
  - **Issue activation key** (only APPROVED → confirm → shows raw key ONCE in
    a copy-to-clipboard panel, same UX as ActivationKeys.jsx)
  - **Mark key sent** (only ACTIVATION_KEY_ISSUED → confirm)
  - **Converted-from** link when `converted_request_id` present (enquiry id)

`platformService` additions mirror enquiry methods + `issueActivationKey`,
`markKeySent`. Reuse `enquiryMailto.js` (rename export or add alias).

## 9. Test plan

Backend (`ActivationRequestAdminServiceTest` + integration):
- list/stats/detail scoping (kind=ACTIVATION only; ENQUIRY id → 404)
- every valid/invalid transition; PATCH cannot set KEY_ISSUED/COMPLETED
- issue-key only from APPROVED; sets link+timestamps+event; raw key once;
  second issue → 409
- mark-key-sent gating; mark-contacted gating
- redemption: bound key + matching verified email → COMPLETED + org created;
  mismatched email → 403, nothing provisioned; legacy NULL key → unchanged;
  already-redeemed → 409; expired/revoked → 410/409
- kind isolation: ACTIVATION request doesn't block ENQUIRY dedupe (covered)

Frontend (`ActivationRequests.test.jsx`): mirror Enquiries tests + key-issuance
once-display, approve/reject confirms, terminal hiding, non-admin redirect.

## 10. Implementation phases (proposed)

- **B:** V14 migration + `OwnerActivationKey.intended_email/onboardingRequestId`
  + redemption email check + completion hook + tests
- **C:** `ActivationRequestAdminService` + `PlatformActivationRequestController`
  + service/controller tests
- **D:** `/platform/activation-requests` page + service methods + tests
- **E:** docs + full regression

## 11. Risks & open decisions

1. **V14 required** — prod deploy must apply it before bound issuance works;
   legacy keys unaffected meanwhile.
2. **Email verification dependency** — bound-key check relies on Firebase
   `email_verified`; unverified-email users can't redeem bound keys (intended).
3. **Key delivery remains manual** — `key_sent_*` is an honor-system audit
   field, same as enquiry mark-contacted; no delivery proof.
4. **TTL**: reuse 14-day default; `ttl_days` override capped at 30 pending
   owner confirmation.
5. **Open:** should REJECTED allow resubmission? Currently terminal → new
   request required (consistent with enquiry policy). Confirm with owner.
6. Converted enquiries keep their own CONVERTED history; the linked ACTIVATION
   request is the actionable object — UI should deep-link both ways.

## 12. Files that would change (implementation phase only)

Backend: `V14__*.sql` (new), `OwnerActivationKey.java`,
`OwnerActivationKeyRepository.java` (findByIntendedEmail?), `OwnerRegistrationController.java`
(email check + completion hook), new `ActivationRequestAdminService.java`,
`PlatformActivationRequestController.java`, tests.
Frontend: `pages/platform/ActivationRequests.jsx` (new), `App.jsx`,
`PlatformLayout.jsx`, `lib/services/index.js`, `lib/enquiryMailto.js` (generalize),
tests.
Docs: this file + README.
