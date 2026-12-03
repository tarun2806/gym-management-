# Required Third-Party Accounts

## A. Already exist / configured

| Service | Purpose | Evidence |
|---|---|---|
| GitHub (`tarun2806/gym-management-`) | Source repo, CI | remote `origin`, commit `ee9d557` pushed |
| Firebase project `gym-management-1d3a8` | Auth + (vestigial) Firestore | `frontend/src/lib/firebase.js`, `firebase.json`, `.firebaserc` |
| Gmail SMTP (app password) | Member invite emails | `MAIL_*` env in `application.yml`; `EmailService` |

## B. Must be created

| Service | Signup | Reason | Plan | Credentials needed | Depends on |
|---|---|---|---|---|---|
| **Vercel** | https://vercel.com/signup | Frontend hosting | Hobby $0 | GitHub OAuth login; project env vars | GitHub |
| **Render** | https://render.com/register | Backend hosting (Docker) | Free demo / $7 paid | GitHub OAuth; service env vars | GitHub, MySQL host |
| **MySQL 8.4 host** | Enzonic https://enzonic.dev (free, no card) or Aiven https://aiven.io ($5/mo) | Managed DB — Render has no MySQL | Free / $5 | JDBC host, port, db name, user, password, TLS CA | none |

## C. Require verification before use

| Service | What to verify |
|---|---|
| Enzonic free tier | Actual console allocation (published limits inconsistent: 5×1GB/3GB vs 10×3GB/10GB), region (US only today → latency from India), TLS cert chain for verified JDBC TLS, scale-to-zero wake behavior with Flyway |
| Render free tier | 512 MB sufficiency for Spring Boot + Firebase Admin (needs `-Xmx` tuning); 15-min spin-down acceptable for demo |
| Aiven Developer $5 | Card verification flow at billing-group setup |
| Domain registrar + DNS | If custom domain wanted (app works on `*.vercel.app` + `*.onrender.com` without one) |

## D. Optional

| Service | Reason |
|---|---|
| Domain (e.g., Cloudflare/Namecheap) | `app.gympro.in` style branding; free DNS via Cloudflare |
| Error tracking (Sentry free tier) | Production error visibility — not implemented in code |
| Uptime monitor (UptimeRobot free) | External health checks on `/api/health` |

## E. Not required

- Redis — no shared cache/session need at single-instance scale
- Load balancer — single instance; add when metrics justify
- SMS/OTP provider — feature not implemented
- Analytics/CAPTCHA — not implemented
- Cloud object storage — no file uploads
- Stripe — Razorpay code retained but dormant; no checkout active
