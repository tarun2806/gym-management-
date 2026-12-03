# Owner Acceptance Checklist — Phase 7C

Perform on `https://gympro-taupe-ten.vercel.app` with authorized accounts. ☐ = verify manually.

## Platform admin (`/#/platform`)
- ☐ Login as platform admin → dashboard loads
- ☐ Create subscription plan (after you approve plan config)
- ☐ View org list, suspend/reactivate an org (use a TEST org, not real customer)

## Organization owner
- ☐ Login → dashboard shows org metrics
- ☐ Settings: update gym info, preferences
- ☐ Branches: create/edit/deactivate a test branch
- ☐ Members: add member (with email → invite sent IF SMTP configured), edit, deactivate
- ☐ Membership plans: create plan, assign to member, set dates
- ☐ Trainers: add trainer, assign branch
- ☐ Classes: create class, assign trainer, set capacity
- ☐ Attendance: check member in/out, view history
- ☐ Payments: record offline payment, view invoice
- ☐ Reports: verify numbers match member/payment data
- ☐ Subscription: view `/api/me/subscription` status

## Staff / branch manager
- ☐ Login → verify only assigned branch data visible
- ☐ Attempt to access other branch's records → denied
- ☐ Member check-in works

## Trainer
- ☐ Login → sees training features only
- ☐ Cannot access payments/admin sections

## Member (portal)
- ☐ Login → sees own dashboard only
- ☐ View own membership, attendance, payments, classes
- ☐ Book/cancel class within capacity
- ☐ Cannot see other members' data

## Cross-cutting
- ☐ Logout → session cleared, protected routes redirect to login
- ☐ Refresh on deep link (e.g. `/members`) → app loads, not 404
- ☐ Mobile viewport: sidebar collapses, forms usable
- ☐ Invalid login → error message, no crash
- ☐ Slow network → loading states show, no fake success

## Sign-off
Owner name: ______ Date: ______ Result: PASS / ISSUES FOUND (list): ______
