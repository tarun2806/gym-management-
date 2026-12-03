# Owner Decision Register — Phase 7D

All items require YOUR input. Nothing below has been invented or actioned. Recommendations are suggestions only.

## 1. Subscription plans — BLOCKS revenue features
Prod `subscription_plans` is empty. Needed per plan:
- Name, annual price (INR), billing interval, trial days, feature list
- Optional: member/trainer/branch limits (requires V9 migration — see #2)

| Plan | Name | Price ₹/yr | Trial days | Notes |
|---|---|---|---|---|
| 1 | ______ | ______ | ______ | ______ |
| 2 | ______ | ______ | ______ | ______ |
| 3 | ______ | ______ | ______ | ______ |

Recommendation: 2–3 tiers (e.g. Starter/Growth/Pro). I will create via platform admin API after approval — not raw SQL.

## 2. Plan quota enforcement
- Option A: add `max_members`/`max_trainers`/`max_branches` columns (V9 migration) + enforce on member/trainer/branch creation
- Option B: all plans same limits (binary entitlement — current behavior)
**Decision:** A or B? If A, provide limits per plan.

## 3. Membership policies
- Renewal: dedicated "renew" action vs edit end-date?
- Grace period after expiry before deactivation? (currently: immediate at midnight via scheduler)
- Cancellation/refund rules?
- Proration on plan change?

## 4. Payments
- Razorpay: test keys first, then live? Which features gated?
- Is offline payment recording (already working) sufficient for launch?
- GST/invoice numbering requirements?
- Refund policy?

## 5. Email (SMTP)
- Provider: Gmail app-password, or dedicated (SES/SendGrid)?
- Sender address (`MAIL_FROM`)?
- Which events email: invitations only, or also expiry/booking alerts?

## 6. Database backup
- Approve daily `mysqldump` → encrypted → object storage?
- Retention (recommend 30 days)?
- Who owns restore drills?
- **Required before real customer data.**

## 7. Infrastructure spend
- Stay on Render free (cold starts ~1min) or upgrade $7/mo?
- TiDB plan: verify current tier's backup retention in console
- Custom domain for frontend/backend?

## 8. Go-live scope
- Launch to real gyms immediately, or soft-launch with 1–2 friendly gyms first?
- Seed demo org for testing or keep prod clean?

## Sign-off
Owner: ______ Date: ______ Approved items: ______
