/**
 * Canonical invitation status for the staff invitations table.
 * Prefers the server-computed `status` field; falls back to deriving it
 * from redeemed_at / revoked_at / expires_at so older backends still render
 * correctly. Returns one of: Pending | Redeemed | Revoked | Expired.
 */
export function inviteStatus(inv) {
  const s = (inv?.status || "").toLowerCase();
  if (s === "redeemed" || s === "revoked" || s === "expired" || s === "pending") {
    return s[0].toUpperCase() + s.slice(1);
  }
  if (inv?.redeemed_at) return "Redeemed";
  if (inv?.revoked_at) return "Revoked";
  if (inv?.expires_at && new Date(inv.expires_at) < new Date()) return "Expired";
  return "Pending";
}
