// Builds the member-facing invitation URL on the *frontend's own* origin, so
// links always point at the deployed app (Vercel prod, localhost in dev)
// regardless of backend APP_BASE_URL configuration.
const BASE_URL = import.meta.env.VITE_APP_BASE_URL || window.location.origin;

export function buildInviteLink(token) {
  return `${BASE_URL}/#/login?mode=member&token=${encodeURIComponent(token)}`;
}
