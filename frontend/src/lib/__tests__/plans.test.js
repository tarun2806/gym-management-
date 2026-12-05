import { describe, it, expect } from "vitest";
import {
  validatePlan,
  isPlanActive,
  isPlanVisible,
  DURATION_UNITS,
  ACCESS_TYPES,
  PLAN_STATUSES
} from "../plans";

const validInput = {
  name: "Monthly Membership",
  price: 1499,
  duration_value: 1,
  duration_unit: "month",
  benefits: ["Gym floor access", "Locker access"]
};

describe("validatePlan — happy path", () => {
  it("accepts a fully valid payload and returns an API-ready body", () => {
    const result = validatePlan(validInput);
    expect(result.ok).toBe(true);
    if (result.ok) {
      expect(result.value.name).toBe("Monthly Membership");
      expect(result.value.price).toBe(1499);
      expect(result.value.discount_price).toBeNull();
      expect(result.value.duration_value).toBe(1);
      expect(result.value.duration_unit).toBe("month");
      expect(result.value.duration).toBe("1 month");
      expect(result.value.benefits).toBe(JSON.stringify(["Gym floor access", "Locker access"]));
      expect(result.value.features).toBe(result.value.benefits);
      expect(result.value.status).toBe("active");
      expect(result.value.member_capacity).toBe(1);
    }
  });

  it("accepts every duration unit", () => {
    for (const unit of DURATION_UNITS) {
      const result = validatePlan({ ...validInput, duration_value: 2, duration_unit: unit });
      expect(result.ok, `unit="${unit}"`).toBe(true);
    }
  });

  it("pluralizes the legacy duration label", () => {
    const result = validatePlan({ ...validInput, duration_value: 3, duration_unit: "month" });
    expect(result.ok && result.value.duration).toBe("3 months");
  });

  it("accepts a valid discount below the original price", () => {
    const result = validatePlan({ ...validInput, price: 3999, discount_price: 2999 });
    expect(result.ok).toBe(true);
    if (result.ok) expect(result.value.discount_price).toBe(2999);
  });

  it("accepts draft status and multi-member capacity", () => {
    const result = validatePlan({ ...validInput, status: "draft", member_capacity: 4, name: "Family" });
    expect(result.ok).toBe(true);
    if (result.ok) {
      expect(result.value.status).toBe("draft");
      expect(result.value.member_capacity).toBe(4);
    }
  });

  it("trims benefit strings and drops empties", () => {
    const result = validatePlan({ ...validInput, benefits: ["  Gym  ", "", "  "] });
    expect(result.ok).toBe(true);
    if (result.ok) expect(JSON.parse(result.value.benefits)).toEqual(["Gym"]);
  });
});

describe("validatePlan — rejections", () => {
  it("rejects an empty name", () => {
    expect(validatePlan({ ...validInput, name: "  " }).ok).toBe(false);
  });
  it("rejects a missing or zero original price", () => {
    expect(validatePlan({ ...validInput, price: "" }).ok).toBe(false);
    expect(validatePlan({ ...validInput, price: 0 }).ok).toBe(false);
    expect(validatePlan({ ...validInput, price: -5 }).ok).toBe(false);
  });
  it("rejects discount >= original price", () => {
    const result = validatePlan({ ...validInput, price: 1000, discount_price: 1000 });
    expect(result.ok).toBe(false);
    if (!result.ok) expect(result.error).toMatch(/lower than/i);
    expect(validatePlan({ ...validInput, price: 1000, discount_price: 1200 }).ok).toBe(false);
  });
  it("rejects zero or negative discount", () => {
    expect(validatePlan({ ...validInput, discount_price: 0 }).ok).toBe(false);
    expect(validatePlan({ ...validInput, discount_price: -1 }).ok).toBe(false);
  });
  it("rejects offer end before offer start", () => {
    const result = validatePlan({
      ...validInput,
      offer_start_at: "2026-01-10T00:00:00.000Z",
      offer_end_at: "2026-01-01T00:00:00.000Z"
    });
    expect(result.ok).toBe(false);
    if (!result.ok) expect(result.error).toMatch(/offer end/i);
  });
  it("rejects invalid duration unit/value", () => {
    expect(validatePlan({ ...validInput, duration_unit: "fortnight" }).ok).toBe(false);
    expect(validatePlan({ ...validInput, duration_value: 0 }).ok).toBe(false);
    expect(validatePlan({ ...validInput, duration_value: "" }).ok).toBe(false);
  });
  it("rejects member_capacity below 1 and negative visit_limit", () => {
    expect(validatePlan({ ...validInput, member_capacity: 0 }).ok).toBe(false);
    expect(validatePlan({ ...validInput, visit_limit: -1 }).ok).toBe(false);
  });
});

describe("status helpers", () => {
  it("isPlanActive is true only for active", () => {
    expect(isPlanActive({ status: "active" })).toBe(true);
    expect(isPlanActive({ status: "draft" })).toBe(false);
    expect(isPlanActive({ status: "inactive" })).toBe(false);
  });
  it("isPlanVisible excludes only inactive", () => {
    expect(isPlanVisible({ status: "active" })).toBe(true);
    expect(isPlanVisible({ status: "draft" })).toBe(true);
    expect(isPlanVisible({ status: "inactive" })).toBe(false);
  });
  it("exposes the expected constants", () => {
    expect(DURATION_UNITS).toEqual(["day", "week", "month", "year"]);
    expect(PLAN_STATUSES).toEqual(["draft", "active", "inactive"]);
    expect(ACCESS_TYPES).toContain("off_peak");
  });
});
