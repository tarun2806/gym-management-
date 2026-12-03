# Feature Completion Matrix — Phase 5

Classification verified by Phase 4 endpoint mapping (78 frontend paths → 128 backend endpoints, 0 missing) + this phase's entity/service inspection. "Complete" = implemented + authz-enforced + tested; not merely present.

| Module | Status | Evidence / gap |
|---|---|---|
| Auth (Firebase + RBAC) | Complete | 108 backend tests incl. isolation/authz suites |
| Dashboard & reports | Complete | `DashboardController`; metrics from real DB records |
| Members CRUD/search/filter | Complete | `MemberController`; status Active/Inactive; `MembershipExpiryScheduler` auto-expires daily |
| Member invitations | Complete (email config-blocked) | `MemberInvitationController`; SMTP unset on Render |
| Member self-service portal | Complete | `MemberSelfController` `/api/me/*` |
| Membership plans (gym plans) | Complete | `MembershipPlanController` + `MembershipPlan` entity |
| Member memberships (assign/renew/expire) | Complete | fields on `Member` (planId, startDate, expiryDate, status); scheduler expires daily; **no explicit renewal/cancel API — status is date-driven** |
| Trainers & staff | Complete | `TrainerController`, `OrganizationMembership` roles; self-role-escalation blocked (`AdminRoleEscalationTest`) |
| Classes & bookings | Complete | `ClassController`; duplicate-booking prevention exists; capacity via bookings count |
| Attendance | Complete | `AttendanceController` check-in/check-out/history; V1 schema |
| Payments (records) | Complete | `PaymentController`, `InvoiceController`, `ExpenseController`, `PayrollController` |
| Payment gateway (Razorpay) | **Config-blocked** | code complete + webhook HMAC; needs keys + owner approval |
| Subscription management (platform) | Complete code / **empty prod data** | `PlatformAdminController` + `SubscriptionController`; plans table empty in prod |
| Subscription entitlement gating | Complete | `SubscriptionService` + `OrgContextService` (TRIALING/ACTIVE/PAST_DUE entitled; grandfathered orgs) |
| **Plan limits/quotas (members/trainers/branches)** | **NOT IMPLEMENTED** | `SubscriptionPlan` has no limit columns; `features` is free text; entitlement is binary. Requires V9 migration + business rules — see BUSINESS_DECISIONS_REQUIRED |
| Subscription history | Partial | `SubscriptionEvent`, `SubscriptionPayment` entities exist; no dedicated history UI verified |
| Organizations & branches | Complete | `OrgController`; branch isolation enforced |
| Owner activation keys | Complete | `OwnerRegistrationController` + activation-keys API |
| Platform administration | Complete | `PlatformAdminController` `/api/platform/*` |
| Settings | Complete | `SettingsController` `/api/settings/{key}` |
| Workout & diet plans | Complete | `PlanController` CRUD both |
| PT packages/sessions | Complete | `PtController` |
| Equipment | Complete | `EquipmentController` (incl. maintenance_log JSON) |
| Inventory/products/stock | Complete | `InventoryController` stock-movements audit trail |
| Notifications (in-app) | **Partial** | `MeController` notification-state + `NotificationController` exists but **frontend doesn't call `/api/notifications`**; page uses local state |
| Email notifications | Config-blocked | `EmailService` exists; no SMTP creds |
| Expiry notifications | Partial | scheduler marks Inactive; notification emission unverified |

## Dependency map (critical path)

```
Owner activation key → org created → subscription (trial/plan) → entitlement gate
  → members invited → member registers (Firebase) → membership assigned (plan+dates)
  → attendance/payments/classes accumulate → reports/dashboard
Platform admin → subscription plans → org subscription → billing cycle → renewal/expiry
```

Entitlement gate (`OrgContextService`) blocks paid features when subscription is
CANCELLED/EXPIRED — every business controller passes through it.
