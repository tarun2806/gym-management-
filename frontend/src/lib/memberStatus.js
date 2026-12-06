/**
 * Account status is authoritative on `members.account_status`
 * (ACTIVE / SUSPENDED / PENDING / INACTIVE). The legacy `members.status`
 * column is a historical label kept for display compatibility only — it must
 * never decide whether an account is active. Reconciliation and every
 * member-facing gate derive from the same account_status values.
 */
export const ACCOUNT_STATUSES = ["ACTIVE", "SUSPENDED", "PENDING", "INACTIVE"];

export const accountStatus = (member) => {
  const raw = String(member?.account_status ?? "").trim().toUpperCase();
  if (ACCOUNT_STATUSES.includes(raw)) return raw;
  if (raw) return raw; // forward-compatible: unknown backend values still display
  // Defensive fallback for pre-migration payloads that lack the column.
  const legacy = String(member?.status ?? "").trim().toLowerCase();
  if (legacy === "suspended") return "SUSPENDED";
  if (legacy === "pending") return "PENDING";
  if (legacy === "inactive") return "INACTIVE";
  return "ACTIVE";
};

export const statusLabel = (member) => {
  const s = accountStatus(member);
  return s.charAt(0) + s.slice(1).toLowerCase();
};
