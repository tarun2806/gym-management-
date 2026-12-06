# GymPro Database Audit & Remediation (V23–V24)

Read-only audit of migrations V1–V22, all 35 JPA entities, repositories, and
org-scoping services, followed by forward-only remediation migrations.

## Schema inventory (34 tables)

| Domain | Tables |
|---|---|
| Identity & tenancy | `users`, `organizations`, `organization_memberships`, `branches`, `settings`, `system_logs` |
| Platform / onboarding | `subscription_plans`, `organization_subscriptions`, `subscription_payments`, `subscription_events`, `owner_activation_keys`, `onboarding_requests`, `onboarding_request_events`, `membership_plan_templates` |
| Gym operations | `membership_plans`, `trainers`, `members`, `member_subscriptions`, `classes`, `class_bookings`, `attendance`, `workout_plans`, `diet_plans`, `pt_packages`, `pt_sessions`, `equipment`, `products`, `stock_movements` |
| Finance | `payments`, `invoices`, `expenses`, `payroll_entries` |
| Comms / invites | `member_invitations`, `notifications` |

Source-of-truth map:

- **User identity** → `users` (Firebase uid = `users.id`)
- **Org membership & role** → `organization_memberships` (unique user+org+branch)
- **Member identity** → `members` (`user_id` unique → portal account)
- **Trainer identity** → `trainers` (`user_id` per org → portal account)
- **Membership status** → `member_subscriptions` (history) + `members.plan_id/expiry_date` (live pointer)
- **Account suspension** → `members.account_status` + suspension audit columns
- **Payment status** → `payments.status` (+ `is_historical`, `paid_at`, verification audit)
- **Collected revenue** → `payments` WHERE `status='completed'` AND `is_historical=0`
- **Historical payment evidence** → `payments.is_historical=1` rows (never revenue)

## Findings & risk register

### Critical
- None found that is exploitable today — org scoping is enforced in
  `OrgContextService` + per-controller `organizationId` filters, and
  `ddl-auto=validate` keeps entities honest. The risks below are
  defense-in-depth gaps, not active leaks.

### High
1. `member_subscriptions` had **zero foreign keys** — orphaned member/plan/payment
   links were possible. → fixed in V24.
2. `member_invitations` had **zero foreign keys** — invite rows could point at
   deleted orgs/members/trainers/users. → fixed in V24.
3. `trainers.user_id` was `VARCHAR(128)` vs `users.id VARCHAR(36)` and had **no
   uniqueness** — duplicate trainer profiles per user+org possible. → type
   aligned in V23, `uq_trainers_user_org` + FK in V24.
4. `payments.plan_id`, `member_subscription_id`, `recorded_by`, `verified_by`
   and all actor columns (`invited_by`, `redeemed_by`, `suspended_by`,
   `approved_by`, `created_by`, `key_sent_by`, `assigned_admin_id`,
   `actor_id`, `performed_by`, `converted_request_id`) were unenforced
   references. → fixed in V24.
5. `subscription_events.subscription_id`, `subscription_payments.plan_id`
   unenforced. → fixed in V24.

### Medium
6. Missing indexes: `payments(member_id)`, `payments(member_subscription_id)`,
   `class_bookings(member_id)`, invite pending-lookup composites. → V23.
7. `classes.instructor` is a free-text name — no trainer FK (design gap;
   `pt_sessions` covers trainer assignment). Documented, not changed.
8. `diet_plans` has no `trainer_id` (workout_plans does) — diet plans cannot be
   attributed to a trainer. Candidate future column.
9. `payroll_entries.employee_id` is polymorphic (staff or trainer) — correctly
   has no FK; documented.
10. `organizations.subscription_tier/max_branches/max_members` are legacy
    entitlement fields superseded by `organization_subscriptions` — not yet
    enforced (known limitation, unchanged).
11. DATETIME(3) (V1–V6) vs DATETIME(6) (V7+) precision inconsistency — cosmetic.

### Low
12. `system_logs` intentionally has no FKs — audit rows must survive parent
    deletion. Documented decision.
13. `settings` is global key-value, not org-scoped — used for platform config.
14. No DB-level "one active subscription per member" constraint — MySQL/TiDB
    lack partial indexes; enforced in `MemberLifecycleService`. Documented.
15. `class_bookings` duplicate prevention is app-level + dedup index (a UNIQUE
    constraint would break cancel→rebook). Documented.
16. Cross-organization composite FKs (e.g., `(member_id, organization_id)` →
    `members`) are the next hardening step — requires unique keys on parent
    `(id, organization_id)` pairs and TiDB verification. Deferred.

## Pre-deploy diagnostics (run read-only on production BEFORE V24)

Any non-zero result means orphan rows exist — clean them first or V24 fails:

```sql
SELECT COUNT(*) FROM member_subscriptions ms LEFT JOIN members m ON ms.member_id=m.id WHERE m.id IS NULL;
SELECT COUNT(*) FROM member_subscriptions ms LEFT JOIN organizations o ON ms.organization_id=o.id WHERE o.id IS NULL;
SELECT COUNT(*) FROM member_subscriptions ms LEFT JOIN membership_plans p ON ms.plan_id=p.id WHERE ms.plan_id IS NOT NULL AND p.id IS NULL;
SELECT COUNT(*) FROM member_subscriptions ms LEFT JOIN payments py ON ms.payment_id=py.id WHERE ms.payment_id IS NOT NULL AND py.id IS NULL;
SELECT COUNT(*) FROM member_invitations i LEFT JOIN organizations o ON i.organization_id=o.id WHERE o.id IS NULL;
SELECT COUNT(*) FROM member_invitations i LEFT JOIN members m ON i.member_id=m.id WHERE i.member_id IS NOT NULL AND m.id IS NULL;
SELECT COUNT(*) FROM member_invitations i LEFT JOIN trainers t ON i.trainer_id=t.id WHERE i.trainer_id IS NOT NULL AND t.id IS NULL;
SELECT COUNT(*) FROM member_invitations i LEFT JOIN users u ON i.invited_by=u.id WHERE u.id IS NULL;
SELECT COUNT(*) FROM member_invitations i LEFT JOIN users u ON i.redeemed_by=u.id WHERE i.redeemed_by IS NOT NULL AND u.id IS NULL;
SELECT COUNT(*) FROM payments p LEFT JOIN membership_plans pl ON p.plan_id=pl.id WHERE p.plan_id IS NOT NULL AND pl.id IS NULL;
SELECT COUNT(*) FROM payments p LEFT JOIN member_subscriptions s ON p.member_subscription_id=s.id WHERE p.member_subscription_id IS NOT NULL AND s.id IS NULL;
SELECT COUNT(*) FROM payments p LEFT JOIN users u ON p.recorded_by=u.id WHERE p.recorded_by IS NOT NULL AND u.id IS NULL;
SELECT COUNT(*) FROM payments p LEFT JOIN users u ON p.verified_by=u.id WHERE p.verified_by IS NOT NULL AND u.id IS NULL;
SELECT COUNT(*) FROM members m LEFT JOIN users u ON m.user_id=u.id WHERE m.user_id IS NOT NULL AND u.id IS NULL;
SELECT COUNT(*) FROM members m LEFT JOIN users u ON m.suspended_by=u.id WHERE m.suspended_by IS NOT NULL AND u.id IS NULL;
SELECT COUNT(*) FROM trainers t LEFT JOIN users u ON t.user_id=u.id WHERE t.user_id IS NOT NULL AND u.id IS NULL;
SELECT COUNT(*) FROM trainers t JOIN trainers t2 ON t.user_id=t2.user_id AND t.organization_id=t2.organization_id AND t.id<t2.id WHERE t.user_id IS NOT NULL;
SELECT COUNT(*) FROM subscription_events e LEFT JOIN organization_subscriptions s ON e.subscription_id=s.id WHERE e.subscription_id IS NOT NULL AND s.id IS NULL;
SELECT COUNT(*) FROM subscription_payments sp LEFT JOIN subscription_plans p ON sp.plan_id=p.id WHERE sp.plan_id IS NOT NULL AND p.id IS NULL;
SELECT COUNT(*) FROM notifications n LEFT JOIN organizations o ON n.organization_id=o.id WHERE n.organization_id IS NOT NULL AND o.id IS NULL;
SELECT COUNT(*) FROM stock_movements sm LEFT JOIN branches b ON sm.from_branch_id=b.id WHERE sm.from_branch_id IS NOT NULL AND b.id IS NULL;
SELECT COUNT(*) FROM stock_movements sm LEFT JOIN branches b ON sm.to_branch_id=b.id WHERE sm.to_branch_id IS NOT NULL AND b.id IS NULL;
SELECT COUNT(*) FROM stock_movements sm LEFT JOIN users u ON sm.performed_by=u.id WHERE sm.performed_by IS NOT NULL AND u.id IS NULL;
SELECT COUNT(*) FROM expenses x LEFT JOIN users u ON x.approved_by=u.id WHERE x.approved_by IS NOT NULL AND u.id IS NULL;
SELECT COUNT(*) FROM owner_activation_keys k LEFT JOIN users u ON k.created_by=u.id WHERE u.id IS NULL;
SELECT COUNT(*) FROM owner_activation_keys k LEFT JOIN users u ON k.redeemed_by=u.id WHERE k.redeemed_by IS NOT NULL AND u.id IS NULL;
SELECT COUNT(*) FROM onboarding_requests r LEFT JOIN onboarding_requests r2 ON r.converted_request_id=r2.id WHERE r.converted_request_id IS NOT NULL AND r2.id IS NULL;
SELECT COUNT(*) FROM onboarding_requests r LEFT JOIN users u ON r.assigned_admin_id=u.id WHERE r.assigned_admin_id IS NOT NULL AND u.id IS NULL;
SELECT COUNT(*) FROM onboarding_requests r LEFT JOIN users u ON r.key_sent_by=u.id WHERE r.key_sent_by IS NOT NULL AND u.id IS NULL;
SELECT COUNT(*) FROM onboarding_request_events ev LEFT JOIN users u ON ev.actor_id=u.id WHERE ev.actor_id IS NOT NULL AND u.id IS NULL;
```

## What was implemented

- **V23** — index-only hardening + `trainers.user_id` type alignment.
- **V24** — 30 foreign keys + `uq_trainers_user_org`, all RESTRICT.
- `Trainer.userId` entity length 128 → 36 (matches `users.id`).

## Intentionally NOT changed

- No composite tenant FKs yet (needs parent unique keys + TiDB perf review).
- No changes to `system_logs`, `settings`, `payroll_entries.employee_id`.
- No data cleanup migrations — legacy reconciliation logic preserved.
- No cascade deletes anywhere.
