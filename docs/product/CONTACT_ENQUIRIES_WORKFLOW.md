# Contact Enquiries & Request Gym Activation — Workflow

Round 17 unified model: public enquiries and activation requests share the
`onboarding_requests` table, discriminated by `kind` and governed by separate
per-kind status machines.

## Architecture

```
Public /contact form ──POST /api/onboarding-requests (kind=ENQUIRY, unauthenticated,
                        5 req/hour/IP)──▶ onboarding_requests + onboarding_request_events
Platform Admin UI ────/api/platform/enquiries/** (platform_admin only)──▶ same tables
INTERESTED enquiry ───POST .../convert──▶ new ACTIVATION request (status NEW)
Existing pipeline ────approve → issue key → redeem──▶ org/branch/trial provisioned
```

No second enquiry table was created — the forms are field-identical, so one
intake pipeline serves both; `kind` keeps the sales and activation workflows
distinguishable. Dedupe is scoped per kind.

## Status lifecycles

**ENQUIRY** (Contact Us):
`NEW → REVIEWED | CONTACTED → INTERESTED → CONVERTED | NOT_INTERESTED | CLOSED`
(CONVERTED / NOT_INTERESTED / CLOSED are terminal)

**ACTIVATION** (Request Gym Activation):
`NEW → CONTACTED | UNDER_REVIEW → APPROVED → ACTIVATION_KEY_ISSUED → COMPLETED`
(COMPLETED reachable only via the atomic redemption hook; REJECTED terminal)

## API contracts

Public:
- `POST /api/onboarding-requests` — `{full_name, organization_name, email, phone,
  city, branch_count, message?, kind?}` → `{received:true, duplicate:boolean}`.
  `kind` ∈ {ACTIVATION (default), ENQUIRY}; anything else → 400. Duplicates get
  the identical response shape — no existence oracle. Validation → 400
  field-level messages. Rate limit → 429.

Platform admin (`requirePlatformAdmin()` on every endpoint):
- `GET /api/platform/enquiries?status&q&page&size` — paged list + search
- `GET /api/platform/enquiries/stats` — real DB counts per status
- `GET /api/platform/enquiries/{id}` — detail + notes + event history
- `PATCH /api/platform/enquiries/{id}` — `{status?, note?}` transition-validated;
  notes appended with `[timestamp admin:uid]` stamp
- `POST /api/platform/enquiries/{id}/mark-contacted` — NEW/REVIEWED → CONTACTED
  + `contacted_at` + audit event (manual confirmation only; nothing is emailed)
- `POST /api/platform/enquiries/{id}/convert` — INTERESTED only → creates linked
  ACTIVATION request, enquiry → CONVERTED + `converted_request_id`

## Manual contact workflow

Admin opens the enquiry → **Contact via Email** opens a `mailto:` draft
(pre-filled recipient/subject/body, fully URL-encoded; missing fields degrade
gracefully). Nothing is sent or recorded by GymPro. After personally sending,
admin clicks **Mark as contacted** → inline confirmation → endpoint records
admin id, timestamp, previous/new status and an audit event. No SMTP, no
automatic email anywhere in the system.

## Conversion

Only `INTERESTED` enquiries convert. Conversion creates an ACTIVATION-kind
`onboarding_requests` row (status NEW) copying applicant details, links it via
`converted_request_id`, and marks the enquiry CONVERTED (terminal). The linked
request then flows through the existing approval → activation-key → redemption
pipeline unchanged — no organization, membership, branch, subscription or key
is created by conversion itself.

## Security controls

- Public endpoint is POST-only; GET/other methods → 401. `/api/platform/**`
  untouched behind Firebase auth + `requirePlatformAdmin()`.
- Client-supplied `status`, `internal_notes`, `assigned_admin_id`, `role`,
  `kind`-abuse fields are ignored or strictly validated.
- Internal notes and event history are never exposed publicly.
- Rate limit: dedicated 5/hour/IP bucket for onboarding submissions.
- `DatasourceSafetyGuard` blocks TiDB Cloud URLs without the `production`
  profile — local/test runs cannot reach production.

## Database changes (V12, V13 — both unapplied on production as of this writing)

- **V12** `subscription_monthly_price`: `subscription_plans.monthly_price`,
  `.code` (unique); `subscription_payments.billing_interval`.
- **V13** `onboarding_requests` + `onboarding_request_events`: applicant fields,
  `email_normalized`/`org_name_normalized` comparison columns, `kind`,
  `status`, `internal_notes`, `assigned_admin_id`, `activation_key_id`,
  `key_sent_*`, `contacted_at`, `approved_at`, `completed_at`,
  `converted_request_id`, `converted_at`; dedupe index
  `(kind, email_normalized, org_name_normalized)`.

## Known limitations

- Duplicate check + insert is transactional but not race-proof (documented in
  `OnboardingRequestService`); residual duplicates are rare and admin-visible.
- In-memory rate limiter is per-instance — adequate for single-instance deploy.
- Plan entitlement limits are metadata only — not backend-enforced.
- Activation-request admin APIs (approve/issue-key UI) are a separate pending
  subphase; conversion output awaits them.
