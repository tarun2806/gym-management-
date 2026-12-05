import { twMerge } from "tailwind-merge";

/**
 * KPI/metric card. `icon` is a lucide component rendered in a tinted tile;
 * `tone` picks the tint (slate|blue|emerald|amber|rose|violet|cyan).
 */
const TONES = {
  slate: "bg-slate-100 text-slate-600",
  blue: "bg-blue-50 text-blue-600",
  indigo: "bg-brand-50 text-brand-700",
  emerald: "bg-emerald-50 text-emerald-600",
  amber: "bg-amber-50 text-amber-600",
  rose: "bg-rose-50 text-rose-600",
  violet: "bg-violet-50 text-violet-600",
  cyan: "bg-cyan-50 text-cyan-600"
};

const StatCard = ({ icon: Icon, label, value, hint, tone = "slate", className = "", onClick }) => {
  const Comp = onClick ? "button" : "div";
  return (
    <Comp
      onClick={onClick}
      className={twMerge(
        "stat-card text-left",
        onClick && "cursor-pointer hover:border-brand-200",
        className
      )}
    >
      <div className="flex items-start justify-between gap-3">
        <p className="stat-label min-w-0">{label}</p>
        {Icon && (
          <div className={twMerge("flex h-10 w-10 shrink-0 items-center justify-center rounded-xl", TONES[tone] || TONES.slate)}>
            <Icon className="h-5 w-5" aria-hidden="true" />
          </div>
        )}
      </div>
      <p className="stat-value truncate">{value ?? "—"}</p>
      {hint && <p className="mt-1.5 truncate text-xs font-medium text-slate-400">{hint}</p>}
    </Comp>
  );
};

export default StatCard;
