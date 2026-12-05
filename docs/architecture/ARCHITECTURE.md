# Architecture Document — GymPro (verified from source)

## Request flow

```
Browser (React SPA, Vercel)
  └─ api() → Authorization: Bearer <Firebase ID token>
             X-Org-Id / X-Branch-Id (selected tenant)
        │
        ▼ HTTPS
Spring Boot API (Render, Docker, Java 25)
  FirebaseTokenFilter   verify ID token (Admin SDK) → sync user → load memberships
  SecurityConfig        stateless; public matchers: /api/health, /api/subscription/plans,
                        /api/owner/validate-key, /api/payments/gateway/webhook, /api/webhooks/**
  OrgContextService     resolve org from X-Org-Id → require active membership →
                        validate branch scope → subscription entitlement gate
  RateLimitFilter       fixed-window in-memory on sensitive endpoints
  Controllers (thin) → Services (business rules) → Repositories (JPA)
        │
        ▼ JDBC + TLS
TiDB Cloud MySQL (schema gympro)
  Flyway V1–V11 migrations · Hibernate ddl-auto=validate · open-in-view=false
```

## Identity model

- `users` — Firebase UID ↔ MySQL user; `platform_admin` boolean (env-bootstrapped only)
- `organization_memberships` — (user, org, branch?, role, status) — multi-org supported
- `organizations`, `branches`, `owner_activation_keys`, `member_invitations` (hashed tokens)
- Subscription: `subscription_plans`, `organization_subscriptions` (1/org), events, payments

## Role-permission matrix (backend-enforced via OrgContextService role sets)

| Role | Members | Attendance | Payments/Invoices | Payroll | Plans | Settings | Classes | Reports |
|---|---|---|---|---|---|---|---|---|
| platform_admin | all orgs | — | — | — | platform plans | — | — | platform metrics |
| org_owner | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |
| org_admin | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |
| branch_manager | branch | branch | branch | — | — | — | ✅ | branch |
| staff | branch | ✅ | record | — | — | — | view | — |
| trainer | — | — | — | — | workout/diet | — | ✅ | — |
| member | self only (`/api/me/*`) | self | self invoices | — | view | — | book | — |

Role sets defined in `OrgContextService` (BACKOFFICE/OPS/FINANCE/PLAN/SETTINGS/PLAN_ADMIN).

## Data integrity

- Unique: `organization_subscriptions.organization_id` (1 sub/org), `uq_membership(user,org,branch)`, invitation/activation token hashes
- FKs: memberships→orgs/users/branches; V8 added tenant lookup indexes
- Transactions on service write paths; scheduler `MembershipExpiryScheduler` daily expiry
