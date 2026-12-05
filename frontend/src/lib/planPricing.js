/**
 * Customer-facing plan pricing helpers. The backend is authoritative —
 * saved plans arrive with server-computed `offerActive`, `payablePrice`,
 * `discountPercent` and `savingsAmount`. These helpers mirror that logic
 * for unsaved editor previews and as a fallback when serialized fields
 * are absent. All display math uses integer cents-free decimal strings
 * converted once to Number for formatting only — never for charging.
 */

const toNumber = (v) => {
  if (v === null || v === undefined || v === "") return null;
  const n = typeof v === "number" ? v : parseFloat(String(v));
  return Number.isFinite(n) ? n : null;
};

/** Offer window: null bounds are unbounded on that side. */
export function offerWindowActive(plan, now = new Date()) {
  const start = plan?.offer_start_at ? new Date(plan.offer_start_at) : null;
  const end = plan?.offer_end_at ? new Date(plan.offer_end_at) : null;
  if (start && now < start) return false;
  if (end && now >= end) return false;
  return true;
}

/** A discount applies only when a positive discount price exists AND the offer window is live. */
export function offerActive(plan, now = new Date()) {
  const discount = toNumber(plan?.discount_price ?? plan?.discountPrice);
  return discount !== null && discount > 0 && offerWindowActive(plan, now);
}

/** Price a customer pays right now: discount inside a live offer, else original. */
export function payablePrice(plan, now = new Date()) {
  const original = toNumber(plan?.price);
  if (original === null) return null;
  if (offerActive(plan, now)) return toNumber(plan.discount_price ?? plan.discountPrice);
  return original;
}

/** Percentage saved vs original price; 0 when no live discount. */
export function discountPercent(plan, now = new Date()) {
  const original = toNumber(plan?.price);
  const discount = toNumber(plan?.discount_price ?? plan?.discountPrice);
  if (!offerActive(plan, now) || original === null || original <= 0 || discount === null) return 0;
  return Math.round(((original - discount) / original) * 10000) / 100;
}

/** Absolute savings vs original price; 0 when no live discount. */
export function savingsAmount(plan, now = new Date()) {
  const original = toNumber(plan?.price);
  const discount = toNumber(plan?.discount_price ?? plan?.discountPrice);
  if (!offerActive(plan, now) || original === null || discount === null) return 0;
  return Math.round((original - discount) * 100) / 100;
}

/**
 * Normalized pricing view for rendering. Prefers server-computed fields
 * (snake_case JSON from the API) and falls back to local calculation.
 */
export function planPricing(plan, now = new Date()) {
  const original = toNumber(plan?.price);
  const serverPayable = toNumber(plan?.payablePrice ?? plan?.payable_price);
  const serverPct = toNumber(plan?.discountPercent ?? plan?.discount_percent);
  const serverSavings = toNumber(plan?.savingsAmount ?? plan?.savings_amount);
  const active = typeof plan?.offerActive === "boolean" || typeof plan?.offer_active === "boolean"
    ? Boolean(plan.offerActive ?? plan.offer_active)
    : offerActive(plan, now);
  const payable = serverPayable ?? payablePrice(plan, now);
  const pct = serverPct ?? discountPercent(plan, now);
  const savings = serverSavings ?? savingsAmount(plan, now);
  return { original, payable, active, discountPercent: pct, savings };
}

const CURRENCY_SYMBOLS = { INR: "₹", USD: "$", EUR: "€", GBP: "£" };

export function currencySymbol(currency) {
  return CURRENCY_SYMBOLS[currency] || "₹";
}

/** Format an amount for display; returns em-dash for missing values. */
export function formatPrice(amount, currency = "INR") {
  const n = toNumber(amount);
  if (n === null) return "—";
  const symbol = currencySymbol(currency);
  const formatted = n.toLocaleString("en-IN", { minimumFractionDigits: n % 1 === 0 ? 0 : 2, maximumFractionDigits: 2 });
  return `${symbol}${formatted}`;
}

/** Human duration label from structured fields, e.g. "3 months". */
export function durationLabel(plan) {
  const value = plan?.duration_value ?? plan?.durationValue;
  const unit = plan?.duration_unit ?? plan?.durationUnit;
  if (value && unit) {
    const plural = Number(value) === 1 ? unit : `${unit}s`;
    return `${value} ${plural}`;
  }
  return plan?.duration || "—";
}

/** Parse a JSON benefits/features column into a clean string array. */
export function parseList(value) {
  if (Array.isArray(value)) return value.map((v) => String(v).trim()).filter(Boolean);
  if (typeof value !== "string" || !value.trim()) return [];
  try {
    const parsed = JSON.parse(value);
    return Array.isArray(parsed) ? parsed.map((v) => String(v).trim()).filter(Boolean) : [];
  } catch {
    return value.split(",").map((v) => v.trim()).filter(Boolean);
  }
}

/** ISO instant → <input type="datetime-local"> value (local time). */
export function toDateTimeLocal(iso) {
  if (!iso) return "";
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return "";
  const pad = (n) => String(n).padStart(2, "0");
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(d.getMinutes())}`;
}

/** <input type="datetime-local"> value → ISO instant string, or null. */
export function fromDateTimeLocal(value) {
  if (!value) return null;
  const d = new Date(value);
  return Number.isNaN(d.getTime()) ? null : d.toISOString();
}
