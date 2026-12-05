# Member Invitation Module — Root Cause Analysis & Fix Report

Date: 2026-12-05 · Status: **implemented locally, all tests green — NOT deployed**

## 1. Root causes (all confirmed with evidence)

### Duplicate invitations
`POST /api/member-invitations` unconditionally inserted a new row — no pending-invitation check. The Members page invite button is shown for every unlinked member, so each click created another pending row (Bhargavi ×2, Shilpa ×2 observed in prod).

### localhost URLs
`EmailService.inviteLink()` builds links from `app.base-url`, which defaults to `http://localhost:5173` (`APP_BASE_URL` env). Production Render has no `APP_BASE_URL` configured → every generated link is localhost and unreachable from other devices.

### "API 404"
Verified live: backend `ResponseStatusException` errors serialize as `{"timestamp","status","error","path"}` with **no `message` field** (Spring Boot default hides exception reasons). `frontend/src/lib/api.js` falls back to `API ${status}` → users saw literal "API 404" instead of "invalid invitation" / "invitation expired". This affected **every** endpoint, not just invites. The redeem route itself exists and works (verified: 401 unauthenticated, correct auth challenge).

### Design constraint discovered
Tokens were stored **hash-only** (`token_hash`, SHA-256) — the raw token is unrecoverable, so "copy existing link" was impossible by design. Resolved via encrypted-at-rest storage (owner-approved Option C).

## 2. Changes made

### Backend
| File | Change |
|---|---|
| `db/migration/V15__member_invitation_token_retrieval.sql` | New: `invite_token_enc VARCHAR(512) NULL` on `member_invitations` |
| `model/MemberInvitation.java` | New `inviteTokenEnc` field |
| `memberinvite/InviteTokenCipher.java` | **New** — AES-256-GCM encrypt/decrypt; disabled when key blank |
| `repository/MemberInvitationRepository.java` | Pending-invite finders (member-scoped and email+role-scoped) |
| `memberinvite/MemberInvitationController.java` | Dedupe in `invite()` (returns `reused:true` + existing token, no insert); enc stored on create **and** resend; new `GET /api/member-invitations/{id}/link`; `link_available` flag in list; `@Transactional` on create |
| `config/GlobalExceptionHandler.java` | **New** — `ResponseStatusException` → `{"message": reason}`; malformed body → 400 message |
| `application.yml` / `application-local.yml` | `app.invite-token-key` ← `APP_INVITE_TOKEN_KEY`; local profile gets a dev-only key |

### Frontend
| File | Change |
|---|---|
| `lib/inviteLink.js` | **New** — `buildInviteLink(token)` uses `VITE_APP_BASE_URL || window.location.origin` → always the deployed app's own domain |
| `lib/services/index.js` | `memberInviteService.link()` → `GET /{id}/link` |
| `pages/members/Members.jsx` | Pending invites get **Copy link** (GET link → clipboard, zero creates) and **Resend** (explicit rotation); modal + copy use `buildInviteLink(token)` |

## 3. Behavior after fix

- Create/copy are separate: copy calls `GET /{id}/link`, never POSTs create.
- Repeated creates for the same pending member/account invite return the **same token** (`reused:true`) — no new row.
- Invite links always use the frontend's own origin → correct on Vercel prod, preview deploys, and localhost dev.
- Error responses now carry real messages ("invalid invitation", "invitation expired") instead of "API 404".
- Expired/revoked/redeemed tokens still rejected (410/409); cross-org link access → 404; raw tokens never logged.

## 4. Tests — all run, actual results

| Suite | Result |
|---|---|
| Backend `mvn clean test` | **295/295** (was 287; +8 invitation tests) — 0 failures |
| `MemberInvitationTest` | 26/26 incl. dedupe-reuse, legacy-row 409, enc roundtrip, link endpoint authz/state checks |
| Frontend Vitest | **216/216** (was 213; +3 `inviteLink` tests) |
| ESLint | 0 errors, 52 pre-existing warnings |
| `vite build` | success |
| Flyway | V15 validated + applied on isolated `gympro_it` (schema v15) |

Note: a concurrent run showed 2 flaky `Contact.test.jsx` timeouts under CPU contention; isolated re-run passed 10/10 and the clean full run passed 216/216.

## 5. Production deployment requirements (owner actions)

1. **Render env — required for copy-link to work in prod:**
   - `APP_INVITE_TOKEN_KEY` = `openssl rand -base64 32` (new random key — do NOT reuse the local dev value)
   - `APP_BASE_URL=https://gympro-taupe-ten.vercel.app` (fixes links inside **emails**; UI copy no longer depends on it)
2. Deploy backend (applies **V15** migration) + frontend.
3. **Existing prod duplicates** (Bhargavi ×2, Shilpa ×2 pending invites): left untouched per safety rules. The newest pending row is reused; older rows expire naturally. Optional cleanup is a separate approved DB task.
4. **Pre-V15 pending invites** have no stored token → create-dedupe returns 409 "use resend"; Resend rotates and stores enc going forward. Self-heals on first resend.
5. If `APP_INVITE_TOKEN_KEY` is unset, everything still works except link recovery (copy → 409 suggesting resend).

## 6. Security notes

- Tokens remain bearer secrets; at-rest they are now AES-256-GCM encrypted (key never in repo for prod; dev key is local-profile only).
- `link` endpoint is staff-scoped + org-checked; redeem still requires Firebase auth; rate limiting unchanged.
- `GlobalExceptionHandler` exposes only `ResponseStatusException` reasons — already client-facing strings; unexpected 500s unchanged.
- Residual race: dedupe is check-then-insert inside a transaction; MySQL lacks partial unique indexes, so two truly simultaneous creates could still insert. Volume is low; acceptable, documented.

## 7. Not done (per constraints)

- No production deploy/push/migration, no prod data changes, no invite revocations.
- E2E Playwright invite flow remains BLOCKED (needs isolated env + `E2E_*` credentials).
