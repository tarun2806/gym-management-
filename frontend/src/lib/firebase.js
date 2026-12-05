import { initializeApp } from "firebase/app";
import { getAuth } from "firebase/auth";
import { getFirestore } from "firebase/firestore";
const env = import.meta.env;
const requiredKeys = [
  "VITE_FIREBASE_API_KEY",
  "VITE_FIREBASE_AUTH_DOMAIN",
  "VITE_FIREBASE_PROJECT_ID",
  "VITE_FIREBASE_STORAGE_BUCKET",
  "VITE_FIREBASE_MESSAGING_SENDER_ID",
  "VITE_FIREBASE_APP_ID"
];
const missing = requiredKeys.filter((key) => !env[key]);
const firebaseConfig = {
  apiKey: env.VITE_FIREBASE_API_KEY,
  authDomain: env.VITE_FIREBASE_AUTH_DOMAIN,
  projectId: env.VITE_FIREBASE_PROJECT_ID,
  storageBucket: env.VITE_FIREBASE_STORAGE_BUCKET,
  messagingSenderId: env.VITE_FIREBASE_MESSAGING_SENDER_ID,
  appId: env.VITE_FIREBASE_APP_ID
};
// Never throw during module evaluation: a missing/invalid env var must not
// blank the whole SPA (public marketing pages included). Instead, auth/db
// stay null and `firebaseConfigError` carries a human-readable reason that
// the UI surfaces as a fallback message.
let app = null;
let auth = null;
let db = null;
let firebaseConfigError = null;
if (missing.length > 0) {
  firebaseConfigError = `Firebase is not configured: missing ${missing.join(", ")}. Set the VITE_FIREBASE_* environment variables and rebuild.`;
} else {
  try {
    app = initializeApp(firebaseConfig);
    auth = getAuth(app);
    db = getFirestore(app);
  } catch (error) {
    firebaseConfigError = `Firebase failed to initialize: ${error?.message || "unknown error"}`;
  }
}
export {
  auth,
  db,
  app,
  firebaseConfig,
  firebaseConfigError
};
