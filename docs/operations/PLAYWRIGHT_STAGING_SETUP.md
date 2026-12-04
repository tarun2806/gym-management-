# Playwright Staging Setup — Authenticated E2E

28 specs are credential-gated and skip cleanly today. This guide enables
them against a **dedicated staging** environment — never production.

## Required env vars (from `e2e/helpers.js`)

| Variable | Persona | Notes |
|---|---|---|
| `E2E_API_BASE_URL` | — | Isolated test backend, e.g. `http://localhost:8091`. **Mandatory** — tests refuse to run authenticated flows without it. |
| `E2E_PASSWORD` | all | Shared password for test accounts |
| `E2E_OWNER_EMAIL` | org_owner | Member of a test org |
| `E2E_PLATFORM_EMAIL` | platform_admin | `platform_admin=true` in DB or via `PLATFORM_ADMIN_EMAILS` |
| `E2E_MEMBER_EMAIL` | member | Linked to a gym member record |
| `E2E_STAFF_EMAIL` | staff | Staff membership |
| `E2E_TRAINER_EMAIL` | trainer | Trainer membership |
| `E2E_ORGADMIN_EMAIL` | org_admin | Org admin membership |
| `E2E_BRANCHMANAGER_EMAIL` | branch_manager | Branch manager membership |

## Account setup [OWNER]

1. Provision a **staging** Firebase project + staging TiDB schema
   (separate from production).
2. Create the 7 accounts above via Firebase Auth; set passwords.
3. Seed memberships in the staging DB (org, branch, roles) — the backend
   resolves roles from MySQL, not client claims.
4. Put values in a local `.env` / CI secrets — **never commit them**.

## Running

```bash
cd frontend
E2E_PORT=5174 E2E_API_BASE_URL=http://localhost:8091 \
  VITE_API_BASE_URL=http://localhost:8091 \
  E2E_OWNER_EMAIL=... E2E_PASSWORD=... npx playwright test
```

(`E2E_PORT` avoids clobbering a dev server on 5173; the spawned Vite
server inherits `VITE_API_BASE_URL`.)

## Coverage once enabled

- auth.spec / auth-security.spec: login, logout, invalid creds, session
  restore, expired auth, protected routes, role guards.
- crud.spec: member/plan/payment CRUD as owner + member scoping.
- journeys / roles-admin-bm / mobile / viewports / shell / routes:
  workflows per persona, mobile viewports, navigation.

## Rules

- Dedicated staging accounts only — no real customer accounts.
- No credentials in source, reports, or logs.
- If any env var is missing, specs skip (not fail) — a skip is not a pass.
- SMTP/Razorpay-dependent flows additionally need the staging SMTP and
  Razorpay **test** keys configured on the test backend.
