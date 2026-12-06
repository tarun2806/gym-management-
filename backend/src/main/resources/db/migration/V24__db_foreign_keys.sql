-- Referential-integrity hardening: add the foreign keys that V1–V22 left
-- implicit. Application code already enforces these relationships; these
-- constraints make the database the final guard.
--
-- PRE-DEPLOY REQUIREMENT: run the orphan-diagnostic SELECTs in
-- docs/audits/DB_AUDIT_REMEDIATION.md against production first. If any
-- returns rows, clean them up before this migration or it will fail.
-- TiDB: FK enforcement requires v6.6+ (GA v8.5); verify the cluster version.
-- All FKs are RESTRICT (default) — no cascading deletes, matching current
-- application behavior (nothing deletes parents today).

-- ── member_subscriptions: the only core table with zero FKs ─────────────
ALTER TABLE member_subscriptions
    ADD CONSTRAINT fk_msub_org      FOREIGN KEY (organization_id) REFERENCES organizations(id),
    ADD CONSTRAINT fk_msub_branch   FOREIGN KEY (branch_id)        REFERENCES branches(id),
    ADD CONSTRAINT fk_msub_member   FOREIGN KEY (member_id)        REFERENCES members(id),
    ADD CONSTRAINT fk_msub_plan     FOREIGN KEY (plan_id)          REFERENCES membership_plans(id),
    ADD CONSTRAINT fk_msub_payment  FOREIGN KEY (payment_id)       REFERENCES payments(id),
    ADD CONSTRAINT fk_msub_created  FOREIGN KEY (created_by)       REFERENCES users(id);

-- ── member_invitations: token rows referenced nothing ───────────────────
ALTER TABLE member_invitations
    ADD CONSTRAINT fk_minv_org        FOREIGN KEY (organization_id) REFERENCES organizations(id),
    ADD CONSTRAINT fk_minv_branch     FOREIGN KEY (branch_id)       REFERENCES branches(id),
    ADD CONSTRAINT fk_minv_member     FOREIGN KEY (member_id)       REFERENCES members(id),
    ADD CONSTRAINT fk_minv_trainer    FOREIGN KEY (trainer_id)      REFERENCES trainers(id),
    ADD CONSTRAINT fk_minv_invited_by FOREIGN KEY (invited_by)      REFERENCES users(id),
    ADD CONSTRAINT fk_minv_redeemed   FOREIGN KEY (redeemed_by)     REFERENCES users(id);

-- ── payments: plan/subscription/user references ─────────────────────────
ALTER TABLE payments
    ADD CONSTRAINT fk_pay_plan       FOREIGN KEY (plan_id)                  REFERENCES membership_plans(id),
    ADD CONSTRAINT fk_pay_msub       FOREIGN KEY (member_subscription_id)   REFERENCES member_subscriptions(id),
    ADD CONSTRAINT fk_pay_recorded   FOREIGN KEY (recorded_by)              REFERENCES users(id),
    ADD CONSTRAINT fk_pay_verified   FOREIGN KEY (verified_by)              REFERENCES users(id);

-- ── members / trainers: user-account links ──────────────────────────────
ALTER TABLE members
    ADD CONSTRAINT fk_members_user        FOREIGN KEY (user_id)     REFERENCES users(id),
    ADD CONSTRAINT fk_members_suspended   FOREIGN KEY (suspended_by) REFERENCES users(id);

ALTER TABLE trainers
    ADD CONSTRAINT fk_trainers_user FOREIGN KEY (user_id) REFERENCES users(id);

-- One trainer profile per user per organization (NULLs remain distinct,
-- so unlinked trainer rows are unaffected).
ALTER TABLE trainers
    ADD UNIQUE KEY uq_trainers_user_org (user_id, organization_id);

-- ── subscription billing ────────────────────────────────────────────────
ALTER TABLE subscription_events
    ADD CONSTRAINT fk_subev_org FOREIGN KEY (organization_id)  REFERENCES organizations(id),
    ADD CONSTRAINT fk_subev_sub FOREIGN KEY (subscription_id)   REFERENCES organization_subscriptions(id),
    ADD CONSTRAINT fk_subev_actor FOREIGN KEY (actor_id)        REFERENCES users(id);

ALTER TABLE subscription_payments
    ADD CONSTRAINT fk_subpay_plan FOREIGN KEY (plan_id) REFERENCES subscription_plans(id);

-- ── misc tenant/user references ─────────────────────────────────────────
ALTER TABLE notifications
    ADD CONSTRAINT fk_notif_org FOREIGN KEY (organization_id) REFERENCES organizations(id);

ALTER TABLE stock_movements
    ADD CONSTRAINT fk_mov_from_branch FOREIGN KEY (from_branch_id) REFERENCES branches(id),
    ADD CONSTRAINT fk_mov_to_branch   FOREIGN KEY (to_branch_id)   REFERENCES branches(id),
    ADD CONSTRAINT fk_mov_performed   FOREIGN KEY (performed_by)   REFERENCES users(id);

ALTER TABLE expenses
    ADD CONSTRAINT fk_exp_approved_by FOREIGN KEY (approved_by) REFERENCES users(id);

ALTER TABLE owner_activation_keys
    ADD CONSTRAINT fk_oak_created_by  FOREIGN KEY (created_by)  REFERENCES users(id),
    ADD CONSTRAINT fk_oak_redeemed_by FOREIGN KEY (redeemed_by) REFERENCES users(id);

ALTER TABLE onboarding_requests
    ADD CONSTRAINT fk_onbr_conv  FOREIGN KEY (converted_request_id) REFERENCES onboarding_requests(id),
    ADD CONSTRAINT fk_onbr_admin FOREIGN KEY (assigned_admin_id)    REFERENCES users(id),
    ADD CONSTRAINT fk_onbr_keyby FOREIGN KEY (key_sent_by)          REFERENCES users(id);

ALTER TABLE onboarding_request_events
    ADD CONSTRAINT fk_onbe_actor FOREIGN KEY (actor_id) REFERENCES users(id);
