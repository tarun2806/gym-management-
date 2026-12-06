import { describe, it, expect } from "vitest";
import { accountStatus, statusLabel } from "../memberStatus";

describe("accountStatus — members.account_status is authoritative", () => {
  it("returns ACTIVE for an active account", () => {
    expect(accountStatus({ account_status: "ACTIVE", status: "Suspended" })).toBe("ACTIVE");
    expect(statusLabel({ account_status: "ACTIVE" })).toBe("Active");
  });

  it("returns SUSPENDED even when the legacy label says Active", () => {
    expect(accountStatus({ account_status: "SUSPENDED", status: "Active" })).toBe("SUSPENDED");
    expect(statusLabel({ account_status: "SUSPENDED" })).toBe("Suspended");
  });

  it("returns PENDING for a pending account", () => {
    expect(accountStatus({ account_status: "PENDING" })).toBe("PENDING");
    expect(statusLabel({ account_status: "PENDING" })).toBe("Pending");
  });

  it("returns INACTIVE for an inactive account", () => {
    expect(accountStatus({ account_status: "INACTIVE" })).toBe("INACTIVE");
  });

  it("ignores plan labels — historical plan_name never affects status", () => {
    const m = { account_status: "SUSPENDED", status: "Suspended", plan_name: "VIP", membership_type: "Premium" };
    expect(accountStatus(m)).toBe("SUSPENDED");
    expect(m.plan_name).toBe("VIP"); // preserved as historical info
  });

  it("handles a missing subscription — status is account-level, not subscription-derived", () => {
    // member_subscriptions may be empty; account_status still decides.
    expect(accountStatus({ account_status: "ACTIVE", plan_id: null, expiry_date: null })).toBe("ACTIVE");
  });

  it("falls back to the legacy label only when account_status is absent", () => {
    expect(accountStatus({ status: "Suspended" })).toBe("SUSPENDED");
    expect(accountStatus({ status: "Pending" })).toBe("PENDING");
    expect(accountStatus({ status: "Active" })).toBe("ACTIVE");
    expect(accountStatus({})).toBe("ACTIVE");
    expect(accountStatus(null)).toBe("ACTIVE");
  });

  it("passes through unknown future account_status values", () => {
    expect(accountStatus({ account_status: "LOCKED" })).toBe("LOCKED");
  });
});
