# GymPro API Reference

Base URL: `/api` (production: `https://gympro-backend-0owr.onrender.com`).

## Conventions

- **Auth**: `Authorization: Bearer <Firebase ID token>` on every non-public endpoint. Stateless — no cookies/sessions.
- **Tenant scope**: `X-Org-Id` and `X-Branch-Id` headers. The backend verifies the caller's membership in that org and their branch visibility; out-of-scope requests return 403.
- **Roles**: `org_owner`, `org_admin`, `branch_manager`, `trainer`, `staff`, `member` (per `organization_memberships`), plus `platform_admin` for `/api/platform/**`.
- **Finance role gate**: `/api/finance`, `/api/payroll`, `/api/expenses` require `org_owner` or `org_admin` (`requireFinance`).
- **Errors**: JSON body `{"message": "..."}`. 401 unauthenticated · 403 forbidden · 404 not found · 409 conflict (duplicate or invalid state transition).
- **Pagination**: list endpoints return arrays or paginated payloads per controller; see individual notes.

## Public endpoints (no auth)

| Method | Path | Purpose |
|---|---|---|
| GET | `/api/health` | Liveness probe (`{"status":"ok"}`) |
| GET | `/api/subscription/plans` | Public plan catalog for marketing pricing page |
| POST | `/api/owner/validate-key` | Validate an owner activation key |
| POST | `/api/onboarding-requests` | Public onboarding/contact intake |
| POST | `/api/payments/gateway/webhook` | Razorpay webhook (signature-verified) |
| OPTIONS | `/**` | CORS preflight |

## Authentication & identity

| Method | Path | Purpose |
|---|---|---|
| GET | `/api/me` | Current user's identity + memberships |
| GET/PUT | `/api/me/profile` | Profile read/update |
| GET/PUT | `/api/me/preferences` | User preferences |
| GET | `/api/me/memberships` | Org memberships for the user |
| GET/POST | `/api/me/notification-state`, `/api/me/notification-state/read` | Notification read state |

## Organizations & branches

| Method | Path | Roles |
|---|---|---|
| GET/POST | `/api/organizations` | authenticated / owner |
| GET | `/api/organizations/{orgId}/branches` | member |
| POST/PUT/DELETE | `/api/organizations/{orgId}/branches[/{branchId}]` | owner/admin |
| PUT/DELETE | `/api/organizations/{orgId}` | owner |
| POST | `/api/organizations/{orgId}/leave` | member |

## Members

| Method | Path | Purpose |
|---|---|---|
| GET/POST | `/api/members` | List / register member |
| GET/PUT/DELETE | `/api/members/{id}` | Detail / update / remove |
| GET | `/api/members/lookup` | Search by name/phone/email (billing autocomplete) |
| GET | `/api/members/active`, `/api/members/expiring` | Filtered lists |
| GET | `/api/members/subscriptions` | Subscription listing |
| GET | `/api/members/reconciliation`, `/api/members/unmapped` | Lifecycle reconciliation views |
| POST | `/api/members/{id}/subscription` | Attach/renew subscription |
| POST | `/api/members/{id}/suspend`, `/api/members/{id}/reactivate` | Lifecycle transitions |
| POST | `/api/members/{id}/historical-payment` | Record reconciled historical payment |

## Membership plans

| Method | Path | Purpose |
|---|---|---|
| GET/POST | `/api/membership-plans` | List / create |
| GET | `/api/membership-plans/catalog` | Public-ish catalog (member purchase flow) |
| PUT/DELETE | `/api/membership-plans/{id}` | Update / remove |
| GET/POST | `/api/membership-plan-templates` | Plan templates |
| POST | `/api/membership-plan-templates/{id}/import` | Import template → plan |
| GET/POST/PUT | `/api/platform/membership-plan-templates` | Platform template admin |

## Payments & billing

| Method | Path | Purpose |
|---|---|---|
| GET/POST | `/api/payments` | List / record payment |
| GET | `/api/payments/{id}` | Payment detail |
| PATCH | `/api/payments/{id}/status` | Status transition (non-verify path) |
| POST | `/api/payments/{id}/verify` | Verify pending payment → `completed` (activates membership when `plan_id`+`member_id` set; 409 otherwise) |
| POST | `/api/payments/{id}/cancel` | Cancel **pending only**, mandatory reason, audit-logged; 409 on completed |
| GET | `/api/payments/summary` | Status buckets incl. cancelled |
| POST | `/api/payments/gateway/create-order` | Razorpay order (server-side amount) |
| POST | `/api/payments/gateway/verify` | Razorpay signature verification |

### Invoices

| Method | Path | Purpose |
|---|---|---|
| GET/POST | `/api/invoices` | List / create (server-computed totals) |
| GET | `/api/invoices/{id}` | Detail with derived status & outstanding |
| PATCH | `/api/invoices/{id}/status` | Manual status transition |
| POST | `/api/invoices/{id}/payments` | Record payment against invoice (creates pending `type=invoice` payment; capped at outstanding; idempotent) |
| POST | `/api/invoices/{id}/cancel` | Cancel unpaid invoice |
| DELETE | `/api/invoices/{id}` | Delete draft only |

Invoice statuses are derived at read time: `draft`, `unpaid`, `partially_paid`, `paid`, `overdue`, `cancelled` (legacy `sent`→unpaid, `voided`→cancelled).

## Finance (owner/admin only)

| Method | Path | Purpose |
|---|---|---|
| GET | `/api/finance/summary?from&to&branch_id` | Revenue, refunds, net revenue, expenses, staff costs, net profit, pending payments, outstanding invoices, unpaid payroll, breakdowns & monthly trend — **cash basis** |
| GET | `/api/finance/pl?from&to&branch_id` | Cash-basis P&L: revenue by source, refunds, expenses by category, staff costs, net profit + margin |
| GET | `/api/finance/employees?q&type&branch_id` | Staff + trainer directory for payroll selection |

## Payroll (owner/admin only)

| Method | Path | Purpose |
|---|---|---|
| GET/POST | `/api/payroll` | List / create entry (`employee_id` validated server-side; net = basic + commission + bonus + allowances + overtime − deductions − advances; `(employee, period)` unique → 409) |
| PATCH | `/api/payroll/{id}` | Edit draft only |
| PATCH | `/api/payroll/{id}/status` | `draft→processed→paid`; payment stamps `paid_at`, `payment_method`, `transaction_reference`, `paid_by` |
| GET | `/api/payroll/{id}/payslip` | Structured payslip data |

## Expenses (owner/admin only)

| Method | Path | Purpose |
|---|---|---|
| GET | `/api/expenses?from&to&category&status&q` | List with filters; returns derived `payment_status` (`unpaid/overdue/paid/cancelled/rejected`) |
| POST | `/api/expenses` | Create (`mark_paid` option) |
| PATCH | `/api/expenses/{id}` | Edit unpaid only |
| PATCH | `/api/expenses/{id}/status` | Approve/reject |
| POST | `/api/expenses/{id}/pay` | Record payment (paid_date + reference) |
| POST | `/api/expenses/{id}/cancel` | Cancel with mandatory reason, audit-logged |
| DELETE | `/api/expenses/{id}` | Unapproved drafts only |

## Attendance

| Method | Path | Purpose |
|---|---|---|
| GET | `/api/attendance/history` | Attendance records |
| POST | `/api/attendance/check-in` | Member check-in |
| POST | `/api/attendance/{id}/check-out` | Check-out |

## Classes & bookings

| Method | Path | Purpose |
|---|---|---|
| GET/POST | `/api/classes` | List / create class |
| PUT/DELETE | `/api/classes/{id}` | Update / remove |
| GET | `/api/classes/{classId}/bookings` | Roster |
| POST | `/api/classes/{classId}/book` | Book (capacity + duplicate checks) |
| POST | `/api/classes/bookings/{bookingId}/cancel` | Cancel booking |

## Trainers

| Method | Path | Roles |
|---|---|---|
| GET/POST | `/api/trainers` | List / create profile |
| GET/PUT/DELETE | `/api/trainers/{id}` | Detail / update / remove |
| GET | `/api/me/trainer` | Own trainer profile |
| POST | `/api/me/trainer/claim` | Claim unlinked trainer profile |
| GET | `/api/me/trainer/clients`, `/plans`, `/sessions`, `/classes` | Trainer self-service views |

## Training plans

| Method | Path | Purpose |
|---|---|---|
| GET/POST | `/api/workout-plans`, PUT/DELETE `/{id}` | Workout plan CRUD |
| GET/POST | `/api/diet-plans`, PUT/DELETE `/{id}` | Diet plan CRUD |
| POST | `/api/diet-plans/ai-generate` | AI diet generation (Gemini, server-side key) |

## PT (personal training)

| Method | Path | Purpose |
|---|---|---|
| GET/POST | `/api/pt-packages`, PUT `/{id}` | PT package CRUD |
| GET/POST | `/api/pt-sessions` | Session list/create |
| PATCH | `/api/pt-sessions/{id}/status` | Session status |

## Inventory

| Method | Path | Purpose |
|---|---|---|
| GET/POST | `/api/products` | Product list/create |
| POST | `/api/products/{id}/stock` | Stock movement (audit-trailed) |
| GET | `/api/stock-movements`, `/api/products/{id}/movements` | Movement history |

## Equipment

| Method | Path | Purpose |
|---|---|---|
| GET/POST | `/api/equipment` | List / create |
| PUT/DELETE | `/api/equipment/{id}` | Update / remove |

## Invitations & onboarding

| Method | Path | Purpose |
|---|---|---|
| GET/POST | `/api/member-invitations` | List / create member invite |
| GET | `/api/member-invitations/{id}/link` | One-time invite link |
| POST | `/api/member-invitations/{id}/resend`, `/revoke` | Lifecycle |
| POST | `/api/member-invitations/redeem`, `/preview` | Public redemption flow |
| POST | `/api/owner/register` | Owner self-registration with activation key |
| GET/POST/PATCH | `/api/onboarding-requests` | Intake + admin workflow |
| GET/PATCH/POST | `/api/platform/activation-requests[/{id}[/issue-key|/mark-key-sent|/mark-contacted]]` | Platform admin |
| GET/PATCH/POST | `/api/platform/enquiries[/{id}[/mark-contacted|/convert]]` | Platform admin |

## Member self-service (`/api/me`)

| Method | Path | Purpose |
|---|---|---|
| GET | `/api/me/member` | Own member profile |
| GET | `/api/me/membership` | Current membership/subscription |
| POST | `/api/me/membership/purchase` | Purchase flow entry |
| GET | `/api/me/attendance`, `/payments`, `/invoices` | Own history |
| GET | `/api/me/workout-plans`, `/diet-plans`, `/classes`, `/class-bookings` | Own plans & bookings |
| POST | `/api/me/class-bookings/{classId}/book`, `/{bookingId}/cancel` | Self booking |

## Platform administration (`/api/platform`, platform_admin)

| Method | Path | Purpose |
|---|---|---|
| GET | `/api/platform/metrics` | Platform KPIs |
| GET/POST | `/api/platform/organizations`, GET `/{id}` | Org directory/detail |
| POST | `/api/platform/organizations/{id}/suspend`, `/reactivate` | Org lifecycle |
| GET/POST/PUT | `/api/platform/subscription-plans[/{id}]` | Billing plan admin |
| GET/POST | `/api/platform/activation-keys`, POST `/{id}/revoke` | Owner activation keys |

## Org administration (`/api/admin`, owner/admin)

| Method | Path | Purpose |
|---|---|---|
| GET | `/api/admin/users`, `/api/admin/users/{id}` | User directory |
| POST/PUT/PATCH/DELETE | `/api/admin/users/{id}`, `/status`, `/{userId}/deactivate` | User management |
| GET/PATCH | `/api/admin/memberships[/{membershipId}[/role|/status]]` | Membership role/status |
| POST | `/api/admin/memberships` | Add member to org |
| POST | `/api/admin/ownership/transfer` | Transfer org ownership |
| GET/POST | `/api/admin/logs` | System log access |

## Subscription billing (org owner)

| Method | Path | Purpose |
|---|---|---|
| GET | `/api/me/subscription` | Org's own subscription status |
| POST | `/api/subscription/checkout` | Razorpay checkout for org plan |
| POST | `/api/subscription/verify` | Verify payment → activate/extend |

## Misc

| Method | Path | Purpose |
|---|---|---|
| GET/PUT | `/api/settings/{key}` | Org settings |
| GET | `/api/dashboard` | Dashboard aggregates (finance roles get revenue fields) |
| GET | `/api/notifications`, POST `/{id}/read` | Notifications |

> This reference was generated from controller mappings in `backend/src/main/java/com/gympro/api/` — it documents only endpoints that exist. Request/response bodies are defined by the controllers and JPA entities; authoritative detail is the code.
