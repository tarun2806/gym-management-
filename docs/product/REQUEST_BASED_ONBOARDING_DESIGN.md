# Round 17 Subphase A — Request-Based Organization Onboarding: Design

Status: **DESIGN ONLY — awaiting review before implementation**
Owner-approved model: **public discovery → contact/request → admin approval →
manual key delivery → secure redemption → org provisioning**.

This document extends `SUBSCRIPTION_BILLING_DESIGN.md`. The subscription
policies (INR, monthly+annual, 30-day trial, 3-day grace) are unchanged; the
30-day trial starts inside the existing atomic redemption transaction.

## 1. Confirmed onboarding architecture

```
Public site (marketing, pricing — no self-serve org creation)
   │  POST /api/onboarding-requests  (unauthenticated, validated, rate-limited)
   ▼
onboarding_requests row (status=NEW) + email to platform admins
   │  Platform admin reviews in /platform dashboard
   │  Manual contact → approve → issue activation key → send manually
   ▼
OwnerActivationKey (existing: hashed, single-use, 14-day expiry)
   optionally bound to applicant email (see §6 decision D2)
   │  Owner signs up → POST /api/owner/register (existing, unchanged)
   ▼
Org + branch + org_owner membership + 30-day trial — one transaction
```

**Hard rule preserved:** a contact request NEVER creates a Firebase user,
organization, branch, subscription, or membership. Provisioning happens only
through the existing authenticated key-redemption path.

## 2. Current-state findings (verified)

| Component | State |
|---|---|
| `OwnerRegistrationController` | Atomic register flow exists and is proven (power fitness org) — **unchanged** |
| `PlatformAdminController` | Key issuance/list/revoke + plan/org/metrics admin APIs exist; `requirePlatformAdmin()` gate works |
| `EmailService` | SMTP sender exists, graceful when unconfigured; invite emails only — needs request-notification + key-delivery templates |
| `RateLimitFilter` | In-memory fixed-window limiter exists; LIMITED list covers owner/member/payment endpoints — **must add the public request endpoint** |
| `PLATFORM_ADMIN_EMAILS` | Env allow-list drives `platform_admin` promotion — reusable as notification recipient list |
| Marketing `Contact.jsx` | Exists as a page (verify whether it has a working form or is static — likely static copy) |
| Activation keys | SHA-256 hashed, single-use conditional redeem, expiry, revoke — all present |
| **Gap** | Keys are **not bound to an email** — any authenticated user holding the raw key can redeem it |

## 3. Data model — new Flyway migration `V13__onboarding_requests.sql`

```sql
CREATE TABLE onboarding_requests (
  id              VARCHAR(36) PRIMARY KEY,
  applicant_name  VARCHAR(120) NOT NULL,
  org_name        VARCHAR(160) NOT NULL,
  email           VARCHAR(160) NOT NULL,
  phone           VARCHAR(30)  NOT NULL,
  city            VARCHAR(120) NOT NULL,
  branch_count    INT          NOT NULL DEFAULT 1,
  message         TEXT         NULL,
  status          VARCHAR(30)  NOT NULL DEFAULT 'NEW',
  internal_notes  TEXT         NULL,
  activation_key_id VARCHAR(36) NULL,          -- set when key issued
  key_sent_at     DATETIME(6)  NULL,           -- admin recorded send time
  created_at      DATETIME(6)  NOT NULL,
  updated_at      DATETIME(6)  NOT NULL,
  KEY idx_onbr_status (status),
  KEY idx_onbr_email (email)
);

CREATE TABLE onboarding_request_events (
  id              VARCHAR(36) PRIMARY KEY,
  request_id      VARCHAR(36) NOT NULL,
  event_type      VARCHAR(40) NOT NULL,        -- STATUS_CHANGED, NOTE_ADDED, KEY_ISSUED, KEY_SENT
  from_status     VARCHAR(30) NULL,
  to_status       VARCHAR(30) NULL,
  actor_id        VARCHAR(36) NULL,
  detail          VARCHAR(500) NULL,
  created_at      DATETIME(6) NOT NULL,
  KEY idx_onbe_req (request_id)
);
```

Forward-only, additive, InnoDB/utf8mb4 — same conventions as V7.

Entities: `OnboardingRequest`, `OnboardingRequestEvent` + repositories.

## 4. Backend endpoints

### Public (unauthenticated)

`POST /api/onboarding-requests`
- Body: applicant_name, org_name, email, phone, city, branch_count, message.
- Backend validation: required fields, email format, phone digits,
  branch_count 1–50, message ≤ 2000 chars. Never trust client.
- **Duplicate detection**: same normalized email + org_name with an
  open status (NEW/CONTACTED/UNDER_REVIEW/APPROVED/ACTIVATION_KEY_ISSUED)
  → 409 `duplicate_request` (prevents request spam per gym).
- Rate limit: add `/api/onboarding-requests` to `RateLimitFilter.LIMITED`
  (stricter per-IP cap configurable, e.g. 5/hour — see open decision D3).
- Side effects: insert row + `STATUS_CHANGED(null→NEW)` event +
  `EmailService.sendOnboardingRequestAlert(...)` to each
  `PLATFORM_ADMIN_EMAILS` address. Email failure must NOT fail the request
  (log + continue — same truthful-delivery contract as invites).
- Response: `{id, status:"NEW"}` only — no internal fields.

### Platform admin (`requirePlatformAdmin()` — same gate as existing)

Under `/api/platform/onboarding-requests`:

| Endpoint | Purpose |
|---|---|
| `GET /` | List requests (filter by status, newest first); never exposes key material |
| `GET /{id}` | Full detail + event history |
| `PATCH /{id}` | Update status (validated transition set) and/or internal_notes; writes event rows |
| `POST /{id}/issue-key` | Generate activation key **bound to this request**; sets `activation_key_id`, status→`ACTIVATION_KEY_ISSUED`; returns raw key ONCE (existing pattern) |
| `POST /{id}/mark-key-sent` | Records `key_sent_at` + event (manual email was sent by admin) |

Status transition rules (enforced server-side):
`NEW → CONTACTED → UNDER_REVIEW → APPROVED → ACTIVATION_KEY_ISSUED → COMPLETED`,
plus `REJECTED` reachable from NEW/CONTACTED/UNDER_REVIEW.
`COMPLETED` is set automatically when the linked key is redeemed
(hook into `OwnerRegistrationController.register` — see §6 D2).

Key issuance reuses the existing generation code path (32-byte SecureRandom,
`gympro_own_` prefix, SHA-256 at rest, 14-day expiry) — extracted/shared, not
duplicated.

## 5. Frontend

- **Public**: new route `/request-activation` (linked from nav, Pricing CTA
  "Start 30-day trial" → request page instead of checkout; Contact page may
  link to it). Form fields exactly per approved spec; client-side validation
  mirrors backend; success screen explains the manual follow-up process.
- **Platform admin**: new `PlatformLayout` nav section "Activation Requests" →
  list view (status badges, submitted date) + detail drawer/page (full
  request, notes editor, status actions, "Issue activation key" button showing
  the raw key once with copy control, "Mark as sent", redemption status from
  linked key).
- No changes to owner registration UI — redemption flow untouched.

## 6. Design decisions requiring owner sign-off

| # | Decision | Options | Recommendation |
|---|---|---|---|
| D1 | Key↔request linkage | (a) `activation_key_id` on request only; (b) also `onboarding_request_id` on `owner_activation_keys` | **(b)** — enables auto-COMPLETED on redemption and audit join; one nullable column |
| D2 | Email-bound keys | Current keys redeemable by ANY authenticated user holding the secret. Requirement §4.5 says "redeemed only by the intended verified email/account" | Add nullable `intended_email` to `owner_activation_keys`; at `register`, if set, require `equalsIgnoreCase` token email else 403. Keys issued outside requests (label-only) keep `null` = unbound. **Recommended — closes the gap without breaking existing keys** |
| D3 | Public endpoint rate limit | Reuse global 20/min vs dedicated stricter bucket (e.g. 5/hour/IP) | Dedicated stricter bucket for this endpoint |
| D4 | Admin notification recipients | `PLATFORM_ADMIN_EMAILS` list (already the admin allow-list) vs separate env | Reuse `PLATFORM_ADMIN_EMAILS`; document that it now also receives request alerts |
| D5 | Completed detection | Poll key redemption status vs webhook-style hook in register tx | Hook inside `register` transaction: after successful redeem, if key has `onboarding_request_id`, set request status COMPLETED + event — atomic, no polling |

## 7. Security checklist (mapped to requirements)

- [x] Public submit creates no user/org/branch/sub/membership — new endpoint writes only `onboarding_requests` + event
- [x] No role/org selection accepted from client — schema has no such fields
- [x] Admin APIs behind existing `requirePlatformAdmin()` (DB flag, not claims)
- [x] Keys: SHA-256 at rest, shown once, single-use conditional UPDATE, expiry, revoke — unchanged
- [x] D2 closes the "anyone with the key" gap for request-issued keys
- [x] Rate limiting on public endpoint (D3)
- [x] Duplicate-request detection on (email, org_name)
- [x] Internal notes/admin fields never in public response
- [x] Audit: `onboarding_request_events` + existing `SystemLog` for key issuance
- [x] Existing atomic provisioning logic untouched

## 8. Test plan

New `OnboardingRequestTest` + `PlatformOnboardingAdminTest`:

- Public submit: valid → 200 + row NEW; missing/invalid fields → 400;
  duplicate open request → 409; rate limit → 429.
- Admin: non-admin → 403 on all request endpoints; admin list/detail OK.
- Status transitions: invalid jump (NEW→COMPLETED) → 409/400; valid chain OK.
- Issue-key: creates hashed key, links request, status→ACTIVATION_KEY_ISSUED,
  raw key returned once; second issue → 409 or supersedes per decision.
- D2: bound key + wrong-email token → 403; right email → proceeds.
- D5: redeem linked key → request auto-COMPLETED in same transaction.
- Email alert: SMTP-unconfigured path returns success anyway (dev-mode log).
- Regression: `OwnerRegistrationTest` 9/9 must still pass unchanged.

## 9. Files expected in Subphase B

Backend: `V13` migration, `OnboardingRequest(Controller/Service/Entity/
Repository/Event)`, `PlatformAdminController` or new
`PlatformOnboardingController`, `RateLimitFilter` LIMITED += request path,
`EmailService` +2 templates, `OwnerActivationKey` +register hook (D1/D2/D5),
`PlatformAdminController.createKey` refactor to share generation.
Frontend: `RequestActivation.jsx` (public), platform admin requests page,
nav entry, Pricing/Home CTA updates, api service methods.
Docs: `docs/product/*` policy docs per directive §10.

## 10. Out of scope (unchanged)

- Subscription billing implementation (separate Subphase B track)
- Member/staff invitation flows
- Plan pricing decisions (still owner-pending)
- Any production data changes

## 11. Amendment — unified request model with `kind` (Contact Enquiries round)

`onboarding_requests` now carries `kind` ∈ {`ACTIVATION`, `ENQUIRY`} plus
`converted_request_id`/`converted_at`. Rationale: the public Contact Us form
and the activation-request form share identical fields and intake validation,
so a second enquiry table would duplicate schema without benefit. The two
workflows stay distinguishable by `kind` and by **separate per-kind status
machines** in `OnboardingRequestStatus`:

- ACTIVATION: NEW → CONTACTED/UNDER_REVIEW → APPROVED → ACTIVATION_KEY_ISSUED
  → COMPLETED (COMPLETED only via redemption hook).
- ENQUIRY: NEW → REVIEWED/CONTACTED → INTERESTED → CONVERTED | NOT_INTERESTED
  | CLOSED (CONVERTED/NOT_INTERESTED/CLOSED terminal).

Dedupe is scoped per kind (`kind` leads the dedupe index). An ENQUIRY in
INTERESTED is converted via `POST /api/platform/enquiries/{id}/convert`, which
creates a linked ACTIVATION request (status NEW) and marks the enquiry
CONVERTED — reusing the existing approval/key/redemption pipeline unchanged.
Contact confirmation is manual (`mark-contacted`); no email is auto-sent.
