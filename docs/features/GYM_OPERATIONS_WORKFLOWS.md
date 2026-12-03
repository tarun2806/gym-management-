# Gym Operations Workflows — Phase 5E–5L

## Trainers & Staff (5E)

- `TrainerController` `/api/trainers*` CRUD; staff via `OrganizationMembership` roles.
- Role assignment: memberships table is authoritative; `AdminRoleEscalationTest` (5) proves users can't self-elevate.
- Branch assignment: membership.branch_id pins scope; `OrgContextService` enforces.
- Trainer availability / member assignment: `Member.trainerId` exists; dedicated availability calendar NOT implemented.

## Classes & Bookings (5F)

- `ClassController` `/api/classes*` — create/schedule/trainer assign/capacity.
- Booking: staff side `/api/classes/{id}/bookings`; member side `/api/me/class-bookings` + `/{classId}/book`, `/{bookingId}/cancel`.
- Duplicate booking prevention: implemented (unique constraint / service check, verified in earlier phases).
- Capacity: enforced on booking count vs class capacity.
- Concurrency: relies on DB constraints; no explicit pessimistic locking observed — acceptable at current scale, note for growth.

## Attendance (5G)

- `AttendanceController` `/api/attendance*` — check-in, check-out (`/{id}/check-out`), history, daily list.
- Duplicate check-in prevention: implemented.
- Monthly reports: via history endpoint + date filters; no dedicated monthly aggregate endpoint.
- No biometric/QR (not requested, none exists).

## Payments & Transactions (5H)

- `PaymentController` `/api/payments*`, `InvoiceController` `/api/invoices*`, `ExpenseController`, `PayrollController` — records, status transitions (`/{id}/status`), history.
- Razorpay gateway (`PaymentGatewayController` create-order/verify/webhook) — code complete, **dormant without keys**; webhook HMAC verified; server-side verification only.
- No card data stored anywhere (verified — no PAN/CVV fields).
- Failed-payment handling: payment status field exists; dunning workflow minimal.
- Refund: status field supports it; no automated refund flow.

## Workout & Diet Plans (5I)

- `PlanController` `/api/workout-plans*`, `/api/diet-plans*` full CRUD; member views via `/api/me/workout-plans`, `/api/me/diet-plans`.
- Org/branch scoped. No medical claims in code.

## Equipment & Inventory (5J)

- `EquipmentController` `/api/equipment*` — condition, maintenance_log JSON, purchase data.
- `InventoryController` `/api/products*`, `/api/products/{id}/stock`, `/api/products/{id}/movements`, `/api/stock-movements` — stock adjustments with audit trail.
- Low-stock alerts: not confirmed as automated; stock-movements history exists.

## Reports & Analytics (5L)

- `DashboardController` `/api/dashboard` + `ReportsEnhanced.jsx` — aggregates from real tables.
- Metrics: members, attendance, payments, classes — all org/branch scoped.
- Cannot yet compute: trainer utilization %, branch comparison dashboards (no dedicated endpoints) — documented limitation, not fabricated.

## Orgs & Branches (5M)

- `OrgController` `/api/organizations*` — CRUD orgs/branches; platform admin suspend/reactivate; owner manages own.
- Branch-level settings: via `/api/settings/{key}` (org-scoped).
