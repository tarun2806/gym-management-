# Round 13 — Phase 6: RBAC, Authorization & Security Audit

Date: 2026-12-05 · Verdict: **PASS** — authorization is centralized, fail-closed, and consistently enforced. Matrix: `docs/security/ROLE_PERMISSION_MATRIX.md` (new authoritative doc).

## A. Executive verdict

**PASS.** Every one of 25 controllers enforces `OrgContextService` authorization; no parallel role logic, no client-trusted roles, no tenant bypass found. Firestore rules deployed and byte-verified (Round 8). 165 rules tests + 182 backend tests pass.

## B. Seven-role permission matrix

See `docs/security/ROLE_PERMISSION_MATRIX.md` — derived mechanically from `OrgContextService` role sets (BACKOFFICE/OPS/FINANCE/PLAN/SETTINGS/PLAN_ADMIN) + per-controller `require*` call extraction (all 25 controllers enumerated). No ambiguous permissions found; member self-service correctly isolated to `/api/me/*`.

## C. Authentication assessment — PASS

- Public chain (Order 1) matches **only**: `/api/health`, `/api/subscription/plans`, `/api/owner/validate-key`, `/api/payments/gateway/webhook`, `/api/webhooks/**`, OPTIONS. Everything else → Order-2 chain `.authenticated()`.
- `FirebaseAuthProvider.verifyIdToken()` — signature + expiry + **project-identity enforcement** (rejects tokens/SA from other Firebase projects); fail-closed when creds absent.
- Live probes: missing/bogus tokens → 401 `{"message":"unauthorized"}`; CORS preflight correct.
- Webhook endpoints verify Razorpay HMAC signature before trusting payload (PaymentGatewayController).

## D. Authorization assessment — PASS

- `OrgContextService` is genuinely the sole authority: `requireMembership` filters `status=="active"`, deterministic multi-membership resolution (branch-header → org-wide → role rank), `requireRole` gates per role-set, `checkOrgStanding` adds org-suspension + subscription-entitlement checks.
- Platform admin = `users.platform_admin` DB flag, env-bootstrapped (`PLATFORM_ADMIN_EMAILS`) — never settable via API or client.
- Per-controller enforcement map (extracted): Admin(16 calls), Member(6), Plan(8), Equipment/Invoice/Payment/Payroll(8 each), Trainer/Class/MemberInvitation/Inventory/Pt/Org/Subscription/Settings/MembershipPlan/PaymentGateway/Dashboard/Me/MemberSelf/Notification/OwnerRegistration — **zero controllers without orgContext/principal usage**.

## E. Organization isolation — PASS

- `X-Org-Id` never trusted alone: `requireMembership` demands active membership in that org; all queries scoped `findByOrganizationId(orgId)` or entity-level `.filter(getOrganizationId().equals(orgId))`.
- Request-body `org_id`/`branch_id` cannot override: `resolveBranchId` pins branch-scoped memberships, validates org-wide branch claims against `branchRepository.findByOrganizationId`.
- Membership status enforced server-side; suspended/inactive → 403.

## F. Branch isolation — PASS

- `readBranchScope`/`canSeeBranch` restrict reads to assigned branch; writes pin `branch_id` to membership branch (mismatch → 403).
- Branch managers cannot reassign `manager_id` or move branches cross-org (controller validation + Firestore rules mirror).

## G. Privilege escalation — PASS

- Activation keys: SHA-256 hash-only storage, single-use atomic `redeem()`, expiry+revocation checks, platform-admin-only generation, `@Transactional` provisioning.
- Membership role changes restricted to `org_owner`/`org_admin`; role whitelists exclude `platform_admin`.
- `users` self-update pins `role` field (Firestore rules) — no self-promotion path.
- AdminController returns safe DTO views (`userView` — no passwordHash; entity also `@JsonIgnore`).

## H. Firestore rules — PASS

Local == deployed (byte-identical, Round 8). 165/165 emulator tests re-verified. Legacy business collections denied; org collections membership-scoped; catch-all deny.

## I. Sensitive data — PASS

`passwordHash` `@JsonIgnore`; AdminController DTOs; error responses contain no internals; no secrets in bundles/repo (verified Rounds 6/9).

## J. Input validation / mass assignment — PASS

All write bodies are `Map<String,Object>` with per-controller field whitelists — unknown fields ignored, protected fields (role/org_id/user_id) either absent from whitelist or pinned/immutable. `join_date`-style extras harmless.

## K. Defects

**None found.** No P0–P2. No fixes required — security architecture is already correct and hardened through Rounds 2–9.

## L. Limitations

- Authenticated production authorization **runtime** verification still pending (no test env).
- Unit tests verify logic; the 165 rules tests + 182 backend tests cover authz conditions, but no live cross-org attack test was executed (by design — would require test accounts).

## Verification

Source-level: OrgContextService (full read), SecurityConfig (full read), all 25 controllers (enforcement grep + spot reads), PaymentGatewayController (HMAC), PlatformAdminController (DB-flag check). Tests: rules 165/165, backend 182/182, vitest 113/113 — all executed this session cycle.

## Safety gate

No rules deployed · no production changes · no commits · docs only (matrix + report + tracker note).
