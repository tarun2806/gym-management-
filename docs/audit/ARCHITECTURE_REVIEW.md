# Round 13 — Phase 5: Architecture, Design & Dependency Audit

Date: 2026-12-05 · Verdict: **PASS — sound layered architecture; minor maintainability observations only.**

## 1. Executive verdict

GymPro's architecture is correct for its scale: a single-tenant-per-request Spring Boot API with centralized authN/authZ, org-scoped JPA persistence, and a thin React client. No redesign warranted. Findings are P3/P4 maintainability notes, not defects.

## 2. Verified architecture (from source, not assumption)

```
React SPA ──api.js──► Spring Boot ──► Firebase Admin verifyIdToken (project-pinned, fail-closed)
                          │
                          ├─ SecurityConfig (stateless, explicit CORS origins)
                          ├─ FirebaseTokenFilter → principal
                          ├─ OrgContextService (sole authZ authority: membership→role→branch→subscription gate)
                          ├─ RateLimitFilter → 25 controllers → 31 repositories → 31 entities → TiDB (Flyway V1–V11, ddl-auto=validate, open-in-view=false)
                          └─ jobs/MembershipExpiryScheduler, mail/EmailService, migration/MigrationImportRunner (one-shot)
```

## 3. Component responsibilities — verified

| Layer | Reality | Assessment |
|---|---|---|
| Controllers (25) | Thin-ish: authz check → parse Map body → repo calls → return entity/list | Acceptable; see F1 |
| Services | Only 3: `OrgContextService` (authZ), `SubscriptionService` (billing logic), `EmailService` | AuthZ correctly centralized; billing logic properly extracted |
| Repositories | 31, org-scoped query methods (`findByOrganizationId…`) | Tenant scoping at query level ✅ |
| Entities | 31 JPA entities matching migrations | `passwordHash` `@JsonIgnore` + AdminController DTOs — no credential leakage path |
| Exceptions | `ResponseStatusException` throughout → consistent `{"message":…}` shape | No `@ControllerAdvice` — acceptable, uniform |

## 4. Dependency direction — PASS

Frontend→api.js→HTTP→filter→controller→repository→DB. No circular deps (build+lint clean), no frontend→persistence paths, no business logic duplicated across tiers. `OrgContextService` is the single authZ owner — no parallel role checks found in controllers (spot-verified Dashboard, Attendance, Plan, Member, Settings, Admin).

## 5. AuthN/AuthZ architecture — PASS

Firebase issues identity → client attaches Bearer → backend verifies signature+project → `AppUserPrincipal` → `OrgContextService` resolves org from `X-Org-Id` header against active `organization_memberships` → role-set gates per module → branch scope via `resolveBranchId`. Client role/org claims never trusted; suspended memberships denied (status check); platform_admin env-bootstrap only.

## 6. Data architecture — PASS

- `organization_id` on every business entity; unique constraints (subscription per org, membership user+org+branch, token hashes); FKs present; `@Transactional` on 13 write paths incl. owner registration (atomic key redeem).
- Frontend `organization_id`→`org_id` normalization consistent (`mapOrg`/`mapBranch`/`mapMembership`).
- No entity/migration mismatch found (ddl-auto=validate would fail startup otherwise — prod is running).

## 7. Feature module boundaries — PASS

Packages map 1:1 to features (`members`, `attendance`, `classes`, `payments`, `training`, `inventory`, `org`, `platform`, `owner`, `memberinvite`, `subscription`, `pt`, `payroll`, `expenses`, `equipment`, `settings`, `notifications`, `dashboard`, `admin`, `auth`, `security`). No orphaned modules; `jobs`/`mail`/`migration`/`config` correctly separated.

## 8. Configuration architecture — PASS

- Frontend: `VITE_*` public config only; missing-config degrades gracefully (Round 5 fix).
- Backend: `.env` via spring-dotenv; `ProductionConfigValidator` fail-fast in prod; secrets gitignored.
- No duplicated config definitions; `.env.example` files document contracts.

## 9. Error propagation — PASS

ApiError(status) client-side ↔ ResponseStatusException server-side; 20s timeout; no unsafe retries; transaction rollback on service writes; scheduler isolated.

## 10. Scalability — appropriate for target usage

HikariCP pooling, paginated list endpoints (`page/size`), `open-in-view=false` (no lazy N+1), index migrations V8, scheduled expiry job. Bundle: lazy-loaded routes (verified build output). No demonstrated need for caching/gateway/microservices — none recommended.

## 11. Architecture diagrams

**AuthN flow:** Firebase Auth → `signInWith*` → ID token → `api()` Bearer → `FirebaseTokenFilter` → `FirebaseAuthProvider.verifyIdToken` (Admin SDK, project check) → `AppUserPrincipal`.

**AuthZ flow:** `X-Org-Id` header → `requireMembership(orgId)` → active-status check → `requireRole(roleSet)` → `resolveBranchId` → controller.

**Deployment topology:** Vercel(static SPA) → HTTPS → Render(Docker Spring Boot) → TLS JDBC → TiDB Cloud; Firebase Auth + Firestore(rules-only) as identity/edge services; GitHub Actions CI.

## 12. Findings by severity

| # | Sev | Finding | Evidence | Correction |
|---|---|---|---|---|
| F1 | P3 | Anemic service layer — business logic lives in controllers (only 3 services for 25 controllers) | `wc -l` + inspection: controllers do validation/repo orchestration directly | Optional future extraction; NOT worth refactor now — logic is correct, tested (182 tests), and controllers stay thin enough (~200–400 LOC) |
| F2 | P4 | No `@ControllerAdvice` — relies on `ResponseStatusException` default handling | grep: zero matches | Acceptable — uniform error shape verified live; add advice only if custom error contract needed |
| F3 | P4 | Entities serialized directly (no DTO layer) | `List<Member>` returns etc. | Safe today (`@JsonIgnore` + AdminController DTOs); revisit if entities gain sensitive fields |
| F4 | P4 | `netlify.toml` obsolete config at root | Round 12 | Remove in cleanup commit (optional) |

**No P0–P2 architectural defects.**

## 13. Corrections performed

None required — no confirmed architectural defect met the "small, safe, necessary" bar. All findings documented as optional improvements.

## 14. Verification

`mvn test` 182/182 (unchanged) · `vitest` 113/113 · `eslint` 0 errors · `build` PASS · layering/authz verified by source inspection this phase.

## 15. Remaining concerns

- Authenticated runtime behavior still unverified end-to-end (no test env — owner decision).
- F1 service-layer extraction is the only substantive future refactor candidate.

## Safety gate

No code/config/infra changes this phase · docs only · no commits.
