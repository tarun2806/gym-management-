import { twMerge } from "tailwind-merge";

const TONES = {
  neutral: "badge-neutral",
  success: "badge-success",
  warning: "badge-warning",
  danger: "badge-danger",
  info: "badge-info"
};

const normalize = (value) => {
  const v = String(value ?? "").toLowerCase();
  if (["active", "paid", "operational", "present", "completed", "approved", "ok", "success"].includes(v)) return "success";
  if (["pending", "expiring", "due", "scheduled", "draft", "trialing"].includes(v)) return "warning";
  if (["inactive", "cancelled", "canceled", "failed", "rejected", "expired", "absent", "overdue", "critical"].includes(v)) return "danger";
  if (["info", "booked", "checked_in", "partial"].includes(v)) return "info";
  return "neutral";
};

/**
 * Semantic status pill. `tone` may be set explicitly; otherwise it is
 * derived from common status vocabulary so identical statuses look
 * identical everywhere.
 */
const StatusBadge = ({ children, tone, className = "", dot = false }) => {
  const resolved = tone || normalize(children);
  return (
    <span className={twMerge("status-badge", TONES[resolved] || TONES.neutral, className)}>
      {dot && <span className="h-1.5 w-1.5 rounded-full bg-current" aria-hidden="true" />}
      {children}
    </span>
  );
};

export default StatusBadge;
