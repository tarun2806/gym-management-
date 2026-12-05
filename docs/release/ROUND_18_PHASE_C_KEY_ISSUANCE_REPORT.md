# Round 18 — Phase C: Email-Bound Key Issuance & Redemption Completion

**Status:** complete — local/test verified only. No production changes.

## 1. Files created / modified

**Created**
- `backend/src/main/resources/db/migration/V14__email_bound_activation_keys.sql`
- `docs/release/ROUND_18_PHASE_C_KEY_ISSUANCE_REPORT.md` (this file)

**Modified**
- `model/OwnerActivationKey.java` — `intendedEmail` field + accessors
- `repository/OnboardingRequestRepository.java` — `findByIdForUpdate` (PESSIMISTIC_WRITE)
- `onboarding/ActivationRequestAdminService.java` — `issueKey()`
- `onboarding/PlatformActivationRequestController.java` — `POST /{id}/issue-key`
- `owner/OwnerRegistrationController.java` — email-binding enforcement + redemption completion hook (+3 injected repos)
- Tests: `ActivationRequestAdminServiceTest` (+3), `OwnerRegistrationTest` (+9, ctor update), `PlatformAdminAccessTest` (+1 endpoint in denial list)

## 2. V14 migration

```sql
ALTER TABLE owner_activation_keys ADD COLUMN intended_email VARCHAR(160) NULL;
```

Single ALTER (TiDB-safe), nullable, no index (no query filters keys by email;
request linkage stays on `onboarding_requests.activation_key_id`).
**Verified on `gympro_it`:** validated 14 migrations, schema v14, column
`varchar(160) NULL`, existing key row preserved, all flyway rows `success=1`.
Legacy keys keep `intended_email NULL` → unchanged any-email redemption.

## 3. Issuance endpoint

`POST /api/platform/activation-requests/{id}/issue-key` — `requirePlatformAdmin()`.

- Loads request via `findByIdForUpdate` (SELECT … FOR UPDATE) → serialized
  concurrent issuance; second call sees `ACTIVATION_KEY_ISSUED` → 409.
- Eligible only from `APPROVED` (`KEY_ISSUABLE`) with `activation_key_id NULL`;
  ENQUIRY kind → 404; missing email → 409.
- Generates `gympro_own_*` (SecureRandom 32B), stores **SHA-256 only**,
  `intended_email` = normalized applicant email, 14-day expiry,
  `created_by` = admin uid, label = org name.
- Sets `activation_key_id`, status → `ACTIVATION_KEY_ISSUED`, audit event
  `ACTIVATION_KEY_ISSUED` (prev APPROVED). All in one transaction.
- Response (raw key **once**): `{request_id, activation_key_id, key, intended_email, expires_at, issued_at}`.
  Hash never returned; key never logged or stored plaintext.

## 4. Email-bound validation & redemption

- `OwnerActivationKey.intendedEmail != null` → `enforceEmailBinding()`:
  principal email (verified Firebase token claim) normalized must equal
  `intended_email` AND `User.isEmailVerified()` must be true → else **403**
  generic "cannot be used with this account" (no email leak).
- `/validate-key`: auth-optional; anonymous callers get `{valid, label,
  email_bound}` — bound flag only, never the intended email; authenticated
  mismatched/unverified users get 403.
- `/register`: binding enforced before slug check and redemption; legacy
  NULL-intended keys skip the check entirely (existing tests prove unchanged).

## 5. Redemption completion hook

Inside the existing `@Transactional register()`: after key redeem + org +
owner membership + branch + trial, `findByActivationKeyId(keyId)` → if
`kind=ACTIVATION` and status `canComplete()` (i.e. `ACTIVATION_KEY_ISSUED`)
→ status `COMPLETED` + `COMPLETED` event (actor = redeemer uid). Same
transaction — any failure rolls back everything. Requests in other states
or kinds are left untouched.

## 6. Security review

- Admin issuance behind `requirePlatformAdmin()` (401/403 tested).
- Raw key: response-only, never persisted/logged/evented.
- `intended_email` never exposed via public endpoints or error messages.
- Server-side binding uses verified-token principal + DB `email_verified`;
  no client claims trusted.
- Atomic `redeem()` unchanged; expiry/revocation/single-use preserved.
- PATCH still cannot reach `ACTIVATION_KEY_ISSUED`/`COMPLETED`.

## 7. Test results (all real, isolated DBs)

- `ActivationRequestAdminServiceTest`: **14/14** — incl. issueKey success
  (hash-only persistence, 14d expiry, event, link), all non-APPROVED statuses
  → 409, linked-key → 409, ENQUIRY → 404, missing email → 409.
- `OwnerRegistrationTest`: **18/18** — bound key match/ mismatch (403,
  no redeem)/unverified (403)/case+whitespace normalization, validate-key
  `email_bound` flag + no `intended_email` leak, mismatched-user 403,
  completion hook (COMPLETED + event), ENQUIRY-kind skip, unlinked key OK.
- `PlatformAdminAccessTest`: **7/7** — issue-key added to non-admin 403 list.
- **Full `mvn test`: 284 tests, 0 failures/errors.** (First run hit stale
  IDE-compiled `.class` files — `mvn clean` resolved; source was correct.)

## 8. Migration verification

Fresh `gympro_it` boot: "Successfully validated 14 migrations", schema v14.
Manual JDBC check: `intended_email varchar(160) NULL` present, flyway history
v13+v14 success, existing key preserved.

## 9. Known limitations

- `key_sent_at`/`key_sent_by` still unset — manual "key sent" confirmation
  endpoint deferred (frontend Phase D or later phase).
- Bound-key redemption requires Firebase `email_verified=true` — applicants
  must verify email before registering (UX implication; frontend should surface it).
- Reissue after lost key response requires revoke + new request flow — no
  reissue endpoint yet (per spec, future phase).
- `validate-key` for bound keys doesn't reveal binding mismatch to anonymous
  callers (by design); authenticated mismatch → 403.
- Frontend `/platform/activation-requests` page not yet built (Phase D).

## 10. Production prerequisites

Deploy applies V14 automatically; existing prod keys unaffected (NULL
intended_email). Issuance endpoint is inert until admin UI exists.
