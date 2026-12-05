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

const FILTERS = ["pending", "redeemed", "revoked", "expired", "all"];

export function inviteFilterCounts(invitations = []) {
  const counts = { pending: 0, redeemed: 0, revoked: 0, expired: 0, all: invitations.length };
  for (const inv of invitations) {
    const s = inviteStatus(inv).toLowerCase();
    if (counts[s] !== undefined) counts[s] += 1;
  }
  return counts;
}

export function filterInvitations(invitations = [], filter = "pending") {
  if (!FILTERS.includes(filter)) filter = "pending";
  if (filter === "all") return invitations;
  return invitations.filter((inv) => inviteStatus(inv).toLowerCase() === filter);
}

/** Tailwind classes for invitation status badges (Pending/Redeemed/Expired/Revoked). */
export const INVITE_STATUS_STYLES = {
  Pending: "bg-amber-50 text-amber-700 border-amber-200",
  Redeemed: "bg-emerald-50 text-emerald-700 border-emerald-200",
  Expired: "bg-slate-100 text-slate-600 border-slate-200",
  Revoked: "bg-rose-50 text-rose-700 border-rose-200"
};
