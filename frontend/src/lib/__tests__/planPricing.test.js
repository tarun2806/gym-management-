import { describe, it, expect } from "vitest";
import {
  offerWindowActive,
  offerActive,
  payablePrice,
  discountPercent,
  savingsAmount,
  planPricing,
  formatPrice,
  durationLabel,
  parseList,
  toDateTimeLocal,
  fromDateTimeLocal
} from "../planPricing";

const NOW = new Date("2026-06-15T12:00:00Z");
const liveOffer = {
  price: 3999,
  discount_price: 2999,
  offer_start_at: "2026-06-01T00:00:00.000Z",
  offer_end_at: "2026-06-30T00:00:00.000Z"
};
const expiredOffer = { ...liveOffer, offer_end_at: "2026-06-01T00:00:00.000Z" };
const futureOffer = { ...liveOffer, offer_start_at: "2026-07-01T00:00:00.000Z" };
const noWindow = { price: 3999, discount_price: 2999 };

describe("offerWindowActive", () => {
  it("is true inside the window and for unbounded offers", () => {
    expect(offerWindowActive(liveOffer, NOW)).toBe(true);
    expect(offerWindowActive(noWindow, NOW)).toBe(true);
    expect(offerWindowActive({ price: 1, offer_start_at: "2026-06-01T00:00:00.000Z" }, NOW)).toBe(true);
  });
  it("is false before start and at/after end", () => {
    expect(offerWindowActive(futureOffer, NOW)).toBe(false);
    expect(offerWindowActive(expiredOffer, NOW)).toBe(false);
  });
});

describe("offerActive / payablePrice", () => {
  it("activates discount only inside a live window", () => {
    expect(offerActive(liveOffer, NOW)).toBe(true);
    expect(offerActive(noWindow, NOW)).toBe(true);
    expect(offerActive(expiredOffer, NOW)).toBe(false);
    expect(offerActive(futureOffer, NOW)).toBe(false);
    expect(offerActive({ price: 100 }, NOW)).toBe(false);
    expect(offerActive({ price: 100, discount_price: 0 }, NOW)).toBe(false);
  });
  it("returns discount inside window, original outside", () => {
    expect(payablePrice(liveOffer, NOW)).toBe(2999);
    expect(payablePrice(expiredOffer, NOW)).toBe(3999);
    expect(payablePrice(noWindow, NOW)).toBe(2999);
    expect(payablePrice({ price: 1499 }, NOW)).toBe(1499);
  });
});

describe("discount math", () => {
  it("computes percent and savings only for live offers", () => {
    expect(discountPercent(liveOffer, NOW)).toBeCloseTo(25.01, 1);
    expect(savingsAmount(liveOffer, NOW)).toBe(1000);
    expect(discountPercent(expiredOffer, NOW)).toBe(0);
    expect(savingsAmount(expiredOffer, NOW)).toBe(0);
    expect(savingsAmount({ price: 100 }, NOW)).toBe(0);
  });
});

describe("planPricing", () => {
  it("prefers server-computed fields when present", () => {
    const view = planPricing({
      price: 3999,
      payablePrice: 2500,
      discountPercent: 37.46,
      savingsAmount: 1499,
      offerActive: true
    }, NOW);
    expect(view.payable).toBe(2500);
    expect(view.discountPercent).toBe(37.46);
    expect(view.savings).toBe(1499);
    expect(view.active).toBe(true);
  });
  it("falls back to local calculation for unsaved forms", () => {
    const view = planPricing(liveOffer, NOW);
    expect(view.active).toBe(true);
    expect(view.payable).toBe(2999);
    expect(view.original).toBe(3999);
  });
});

describe("formatting helpers", () => {
  it("formats INR prices", () => {
    expect(formatPrice(1499, "INR")).toBe("₹1,499");
    expect(formatPrice(999.5, "INR")).toBe("₹999.50");
    expect(formatPrice(null)).toBe("—");
  });
  it("labels durations from structured fields", () => {
    expect(durationLabel({ duration_value: 1, duration_unit: "month" })).toBe("1 month");
    expect(durationLabel({ duration_value: 3, duration_unit: "month" })).toBe("3 months");
    expect(durationLabel({ duration: "1 year" })).toBe("1 year");
  });
  it("parses benefits from JSON, arrays and csv", () => {
    expect(parseList('["a","b"]')).toEqual(["a", "b"]);
    expect(parseList(["a", " ", "b"])).toEqual(["a", "b"]);
    expect(parseList("a, b")).toEqual(["a", "b"]);
    expect(parseList("")).toEqual([]);
    expect(parseList("not json {")).toEqual(["not json {"]);
  });
  it("round-trips datetime-local values", () => {
    const iso = "2026-06-30T18:30:00.000Z";
    const local = toDateTimeLocal(iso);
    expect(local).toMatch(/^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}$/);
    expect(fromDateTimeLocal(local)).toBe(iso);
    expect(toDateTimeLocal(null)).toBe("");
    expect(fromDateTimeLocal("")).toBeNull();
  });
});
