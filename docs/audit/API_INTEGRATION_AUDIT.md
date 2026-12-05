# Round 13 — Phase 4: API Gateway, Contract & Integration Audit

Date: 2026-12-05 · Scope: full frontend↔backend contract verification. Backend source read-only; one frontend fix carried from Phase 3.

## A. Actual API architecture

**No API gateway exists — by design, and appropriately.** Spring Boot is the direct API entry point:

```
React SPA (Vercel static) ──HTTPS──► Render: Spring Boot :8090
   api.js: Bearer <Firebase ID token> + X-Org-Id/X-Branch-Id
        ▼
SecurityConfig → FirebaseTokenFilter (verifyIdToken, project-pinned, fail-closed)
   → OrgContextService (X-Org-Id → active membership → role set → branch scope)
   → RateLimitFilter → Controllers (@RequestBody Map<String,Object>, 68 usages — no typed DTOs)
   → Services → JPA Repositories → TiDB
```

- `api.js` is an **API client, not a gateway** — correct classification.
- Vercel `vercel.json`: SPA rewrite + security headers only; no API proxying.
- Boundaries: authN = Firebase filter; authZ = OrgContextService; tenant = `X-Org-Id` header validated against `organization_memberships`; CORS = explicit origin list.

## B. Backend endpoint inventory

25 controllers, ~90 endpoint mappings (GET/POST/PUT/PATCH/DELETE). All require auth except documented public matchers (`/api/health`, `/api/subscription/plans`, `/api/owner/validate-key`, payment webhooks). Request bodies are uniformly `Map<String,Object>` parsed via `str()`/`body.get()` helpers — field whitelists enforced per controller (e.g., MembershipPlanController reads only name/price/duration/features/status/etc.).

**Backend endpoints with no frontend caller (classified, none deleted):**
- `GET /api/notifications`, `POST /api/notifications/{id}/read` — user-scoped notification store; frontend uses *derived* notifications + `/api/me/notification-state` instead. Backend-only, internally consistent → **intentionally available / possibly legacy**.
- Platform/admin internals (`/api/admin/*`, `/api/platform/*`) — consumed by platform UI where mapped; remainder are administrative surface.
- `MemberSelfController` `/api/me/*` — consumed by MemberPortal.

## C. Contract mapping — verified samples

| Flow | Frontend payload | Backend reads | Verdict |
|---|---|---|---|
| Member create | `join_date` + form fields | `name,email,phone,plan_id,plan_name,membership_type,branch_id,status,trainer_id,send_invite` | ✅ compatible (extra `join_date` ignored — Map body) |
| Attendance check-in | `{member_id, branch_id?}` via service | `member_id` required; `branch_id` optional → `resolveBranchId(orgId, membership, body)` | ✅ branch resolved server-side from membership/header — body cannot override tenant |
| Settings save | arbitrary JSON object | whole body stored as JSON value under `{orgId}:{key}` | ✅ pass-through contract |
| Membership plan CUD | name/price/duration/features/status… | identical field set | ✅ |
| Owner register | `key, org_name, branch_name, gym_name, address, phone` | `key, org_name, branch_name` required; rest optional | ✅ |
| Payments | `member_id, plan_id, amount, idempotency_key, transaction_ref…` | same + `idempotency_key` duplicate prevention | ✅ |

All 49 unique frontend `api()` paths resolve to real backend mappings (Phase 3). Response handling: entities returned as JSON maps/lists; frontend `asEntity()`/`mapOrg`/`mapBranch` normalize `organization_id`→`org_id` consistently.

## D. Auth & tenant propagation — PASS

- Token: `auth?.currentUser.getIdToken()` per request (auto-refresh by SDK); missing token → request proceeds **without** Authorization → backend 401 (fail-closed, correct).
- `X-Org-Id` sourced from `OrganizationContext` selection, persisted per-uid in localStorage; backend validates membership on **every** request — client cannot forge org access.
- `X-Branch-Id` similar; `resolveBranchId()` centralizes branch resolution — body `branch_id`/`org_id` fields are never trusted (DietPlans `org_id:"default-org"` confirmed dead — `PlanController.createDiet` sets `organizationId` from header).
- No query-param org override found; identity fields (`user_id`, `org_id`) pinned or server-derived on writes.

## E. CORS & networking — PASS

- `SecurityConfig`: explicit `allowedOrigins` (env-driven, no wildcard), methods GET/POST/PUT/PATCH/DELETE/OPTIONS, headers `Authorization, Content-Type, X-Org-Id, X-Branch-Id, X-Razorpay-Signature`.
- Live preflight probe (Round 10): correct origin echo, no credentials wildcard.
- API base: `VITE_API_BASE_URL` (prod = onrender.com) + dev fallback `localhost:8090`.

## F. Error handling & reliability — PASS

- Frontend: `ApiError(status,message)`; 204→undefined; JSON error-body extraction; 20s `AbortSignal.timeout`; no automatic retries (non-idempotent POSTs safe); `hasOpenSessionToday` guards duplicate check-ins client-side AND server-side (409).
- Backend: `ResponseStatusException` with safe messages; global error shape `{"message": ...}` — no stack traces (verified live).
- No file upload/download endpoints exist (receipt_url is a plain URL field) — §12 N/A.

## G. Defects

| # | Severity | Finding | Disposition |
|---|---|---|---|
| 1 | P3 | `api.js` unguarded `auth.currentUser` (nullable after Round 5) | **Fixed in Phase 3** — `auth?.currentUser` |
| 2 | P4 | `/api/notifications` endpoints have no frontend consumer | Documented; not deleted (may serve member portal/future use) |
| 3 | P4 | Untyped `Map<String,Object>` request bodies throughout | Intentional current design; field whitelists per controller prevent mass-assignment. DTO migration = optional future improvement |

No P0–P2 defects found.

## H. Verification

- Contract samples traced through controller→service→repository→DB (source-verified).
- `mvn test`: **182/182** (backend unchanged since run) · `vitest`: **113/113** · `eslint`: 0 errors · `build`: PASS.
- Live probes (Round 10): 401s correct, CORS correct, error shape clean.

## Limitations

- Authenticated request/response **runtime** verification still blocked (no test env).
- Contract check sampled high-traffic flows; all 68 body-parsing sites enumerated but not each field-traced — residual risk low given uniform Map+whitelist pattern.

## Safety gate

No backend changes · one frontend file modified (Phase 3 carry-over, verified) · no commits/pushes/deploys · no secrets.
