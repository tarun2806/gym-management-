# GymPro Credential Rotation Checklist

Use this if any credential may have been exposed (shared file, committed accidentally,
left on a shared machine, or as routine hygiene before production).

> Never paste secret values into chat, tickets, or commits. Rotate via each provider's console.

## Priority order

### 1. Firebase Admin service-account key — HIGH
The JSON key file exists on this machine and was copied during setup.
- [ ] Firebase Console → Project `gym-management-1d3a8` → ⚙️ Project Settings → **Service Accounts** → manage keys
- [ ] Generate a **new private key** (or create a new service account with minimal roles)
- [ ] Download JSON → replace `backend/firebase-service-account.json` locally
- [ ] Update Render env `FIREBASE_SERVICE_ACCOUNT_JSON` with new JSON (paste as secret)
- [ ] Restart backend; verify `FirebaseAuthProvider initialized` in logs
- [ ] **Delete the old key** in Firebase Console
- [ ] Revoke sessions if compromise suspected: Firebase Auth → Users → revoke refresh tokens

### 2. TiDB Cloud database user password — HIGH (before prod)
- [ ] TiDB Cloud console → SQL user → reset password for the app user
- [ ] Update `backend/.env` `DB_PASSWORD` locally
- [ ] Update Render `DB_PASSWORD` env var
- [ ] Confirm `DB_URL` uses verified TLS (`sslMode=VERIFY_IDENTITY` or provider CA)
- [ ] Restart backend; confirm Flyway validates at V8 and `/api/health` returns ok

### 3. Firebase Web API key — LOW (public by design)
- Restrict it instead of rotating: Firebase Console → APIs & Services → Credentials → HTTP referrers = your Vercel domain; API restrictions = Identity Toolkit only.
- Rotation only needed if the key was used from unauthorized domains.

### 4. Gmail/SMTP app password — MEDIUM (only if used)
- [ ] Google Account → Security → App passwords → revoke `gympro` entry → generate new
- [ ] Update `MAIL_PASSWORD` in Render env (and local `.env` if used)

### 5. Razorpay keys — MEDIUM (only if payments enabled)
- [ ] Razorpay Dashboard → Settings → API Keys → regenerate
- [ ] Update `RAZORPAY_KEY_ID`, `RAZORPAY_KEY_SECRET`, `RAZORPAY_WEBHOOK_SECRET`
- [ ] Re-register webhook URL/secret in Razorpay dashboard

### 6. GitHub/Vercel/Render account credentials — as needed
- [ ] Enable 2FA on all three accounts
- [ ] Render: rotate any exposed env vars via dashboard → Environment
- [ ] Vercel: env vars are write-only; update + redeploy

## Verification after rotation
1. `cd backend && mvn spring-boot:run` → confirm Firebase init + Flyway V8 + health ok
2. Login via frontend with a real account → dashboard loads
3. Confirm old credentials fail (e.g., old SA key deleted → previous JSON rejected)

## If a secret was committed to git
1. Rotate the credential FIRST (history rewrite does not un-leak it)
2. Then consider `git filter-repo`/BFG cleanup — only with explicit approval; requires force-push coordination
