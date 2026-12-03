# Third-Party Integrations Inventory

| Service | Purpose | Implementation | Status | Account |
|---|---|---|---|---|
| GitHub | Repo + CI | `origin` remote, `.github/workflows/ci.yml` | Active | Existing |
| Firebase Auth | Login/session | `frontend/src/lib/firebase.js`, `AuthContext.jsx`; backend `FirebaseAuthProvider`/`FirebaseTokenFilter` | Active | Existing (`gym-management-1d3a8`) |
| Firebase Hosting | Static deploy + rules tests | `firebase.json`, `test:rules` script | Dormant for app hosting (Firestore unused by app); hosting deploy job in CI | Existing |
| Firestore | Legacy data + rules tests | `firestore.rules`, `firestore-tests/rules.test.js`, `utils/dates.js` Timestamp | Vestigial — app uses MySQL; rules tests still valid | Existing |
| MySQL 8.4 | System of record | Flyway V1–V8, JPA entities | Active | Needs host account |
| Razorpay | Payments | `PaymentGatewayController`, `SubscriptionController`, checkout.js script tag | **Dormant** — no keys; code retained | Not required now |
| SMTP (Gmail app password) | Member invite emails | `EmailService`, `spring-boot-starter-mail`, `MAIL_*` env | Active (if creds set) | Existing Gmail |
| Vercel | Frontend hosting | `frontend/vercel.json` ready | Ready to deploy | Must create |
| Render | Backend hosting | `backend/Dockerfile` ready | Ready to deploy | Must create |
| Enzonic/Aiven | Managed MySQL | none yet (planned) | Required | Must create/verify |
| Unsplash | Marketing images | remote URLs in `pages/marketing/*` | Active | none (hotlinked) |

Not implemented (verified absent): SMS/OTP, analytics, CAPTCHA, object storage, error tracking, WebSockets, Stripe.
