import { planPricing, formatPrice, currencySymbol } from "../../lib/planPricing";

/**
 * Customer-facing price block. Shows the payable price prominently; when a
 * live offer applies it also shows the original price struck through, the
 * discount percentage, savings and offer title/validity. No-discount plans
 * render only the original price — never empty pricing fields.
 *
 * Accepts either an API plan row (server-computed fields) or an unsaved
 * editor form object — planPricing() falls back to local calculation.
 */
const PlanPrice = ({ plan, size = "md", showOffer = true, className = "" }) => {
  const { original, payable, active, discountPercent: pct, savings } = planPricing(plan);
  const currency = plan?.currency || "INR";
  const big = size === "lg";

  if (original === null && payable === null) return null;

  const displayPayable = payable ?? original;

  return (
    <div className={className}>
      <div className="flex flex-wrap items-baseline gap-x-2 gap-y-1">
        <span className={`font-black tracking-tight text-slate-900 ${big ? "text-4xl" : "text-2xl"}`}>
          {formatPrice(displayPayable, currency)}
        </span>
        {active && original !== null && payable !== null && payable < original && (
          <span className="text-sm font-bold text-slate-400 line-through">
            {formatPrice(original, currency)}
          </span>
        )}
        {active && pct > 0 && (
          <span className="rounded-full bg-emerald-100 px-2 py-0.5 text-[10px] font-black uppercase tracking-widest text-emerald-700">
            {pct}% OFF
          </span>
        )}
      </div>
      {active && savings > 0 && (
        <p className="mt-1 text-xs font-semibold text-emerald-600">
          You save {formatPrice(savings, currency)}
          {currencySymbol(currency) === "₹" ? "" : ` ${currency}`}
        </p>
      )}
      {active && showOffer && plan?.offer_title && (
        <p className="mt-1 text-xs font-bold text-indigo-600">{plan.offer_title}</p>
      )}
      {active && showOffer && (plan?.offer_start_at || plan?.offer_end_at) && (
        <p className="mt-0.5 text-[11px] font-medium text-slate-400">
          {[plan.offer_start_at && `from ${new Date(plan.offer_start_at).toLocaleDateString("en-IN")}`,
            plan.offer_end_at && `until ${new Date(plan.offer_end_at).toLocaleDateString("en-IN")}`]
            .filter(Boolean).join(" ")}
        </p>
      )}
    </div>
  );
};

export default PlanPrice;
