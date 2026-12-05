const DURATION_UNITS = ["day", "week", "month", "year"];
const ACCESS_TYPES = ["full", "restricted", "off_peak"];
const BILLING_TYPES = ["one_time", "recurring"];
const CURRENCIES = ["INR", "USD", "EUR", "GBP"];
const PLAN_STATUSES = ["draft", "active", "inactive"];
const isPlanActive = (plan) => plan?.status === "active";
const isPlanVisible = (plan) => plan?.status !== "inactive";

const money = (v) => {
  if (v === null || v === undefined || v === "") return null;
  const n = typeof v === "number" ? v : parseFloat(String(v).replace(/,/g, ""));
  return Number.isFinite(n) ? Math.round(n * 100) / 100 : NaN;
};

const intOrNull = (v) => {
  if (v === null || v === undefined || v === "") return null;
  const n = Number.parseInt(v, 10);
  return Number.isFinite(n) ? n : NaN;
};

const cleanList = (list) =>
  (Array.isArray(list) ? list : [])
    .map((f) => String(f ?? "").trim())
    .filter((f) => f !== "");

/**
 * Client-side mirror of backend PlanPricing.validate — the server remains
 * authoritative, this just fails fast with friendly messages. Returns
 * { ok, value } where value is the API request body.
 */
const validatePlan = (input = {}) => {
  const name = String(input.name ?? "").trim();
  if (!name) return { ok: false, error: "Plan name is required." };
  if (name.length > 120) return { ok: false, error: "Plan name must be 120 characters or fewer." };

  const price = money(input.price);
  if (price === null || Number.isNaN(price)) return { ok: false, error: "Original price is required." };
  if (price <= 0) return { ok: false, error: "Original price must be greater than zero." };

  const discount = money(input.discount_price ?? input.discountPrice);
  if (discount !== null) {
    if (Number.isNaN(discount)) return { ok: false, error: "Discount price must be a number." };
    if (discount <= 0) return { ok: false, error: "Discount price must be greater than zero (leave empty for no discount)." };
    if (discount >= price) return { ok: false, error: "Discount price must be lower than the original price." };
  }

  const offerStart = input.offer_start_at || null;
  const offerEnd = input.offer_end_at || null;
  if (offerStart && offerEnd && new Date(offerEnd) <= new Date(offerStart)) {
    return { ok: false, error: "Offer end must be after the offer start." };
  }

  const durationValue = intOrNull(input.duration_value ?? input.durationValue);
  const durationUnit = String(input.duration_unit ?? input.durationUnit ?? "").trim();
  if (!Number.isInteger(durationValue) || durationValue < 1) {
    return { ok: false, error: "Choose a valid duration." };
  }
  if (!DURATION_UNITS.includes(durationUnit)) {
    return { ok: false, error: "Choose a valid duration unit." };
  }

  const memberCapacity = intOrNull(input.member_capacity ?? input.memberCapacity ?? 1);
  if (!Number.isInteger(memberCapacity) || memberCapacity < 1) {
    return { ok: false, error: "Member capacity must be at least 1." };
  }
  const visitLimit = intOrNull(input.visit_limit ?? input.visitLimit);
  if (visitLimit !== null && (!Number.isInteger(visitLimit) || visitLimit < 0)) {
    return { ok: false, error: "Visit limit cannot be negative." };
  }

  const benefits = cleanList(input.benefits ?? input.features);
  const status = PLAN_STATUSES.includes(input.status) ? input.status : "active";
  const accessType = ACCESS_TYPES.includes(input.access_type) ? input.access_type : "full";
  const currency = CURRENCIES.includes(input.currency) ? input.currency : "INR";
  const billingType = BILLING_TYPES.includes(input.billing_type) ? input.billing_type : "one_time";

  return {
    ok: true,
    value: {
      name,
      price,
      discount_price: discount,
      currency,
      billing_type: billingType,
      status,
      is_featured: Boolean(input.is_featured ?? input.featured),
      access_type: accessType,
      visit_limit: visitLimit,
      member_capacity: memberCapacity,
      duration_value: durationValue,
      duration_unit: durationUnit,
      duration: `${durationValue} ${durationUnit}${durationValue === 1 ? "" : "s"}`,
      benefits: JSON.stringify(benefits),
      features: JSON.stringify(benefits),
      short_description: String(input.short_description ?? "").trim() || null,
      description: String(input.description ?? "").trim() || null,
      offer_title: String(input.offer_title ?? "").trim() || null,
      offer_description: String(input.offer_description ?? "").trim() || null,
      offer_start_at: offerStart || null,
      offer_end_at: offerEnd || null
    }
  };
};

export {
  ACCESS_TYPES,
  BILLING_TYPES,
  CURRENCIES,
  DURATION_UNITS,
  isPlanActive,
  isPlanVisible,
  PLAN_STATUSES,
  validatePlan
};
