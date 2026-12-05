import { describe, it, expect } from "vitest";
import { inviteStatus } from "../inviteStatus";

const future = new Date(Date.now() + 86400000).toISOString();
const past = new Date(Date.now() - 86400000).toISOString();

describe("inviteStatus", () => {
  it("uses the server-computed status field", () => {
    expect(inviteStatus({ status: "redeemed", expires_at: future })).toBe("Redeemed");
    expect(inviteStatus({ status: "revoked" })).toBe("Revoked");
    expect(inviteStatus({ status: "expired" })).toBe("Expired");
    expect(inviteStatus({ status: "pending" })).toBe("Pending");
  });

  it("falls back to timestamps when status is absent (legacy backend)", () => {
    expect(inviteStatus({ redeemed_at: past, expires_at: future })).toBe("Redeemed");
    expect(inviteStatus({ revoked_at: past, expires_at: future })).toBe("Revoked");
    expect(inviteStatus({ expires_at: past })).toBe("Expired");
    expect(inviteStatus({ expires_at: future })).toBe("Pending");
  });

  it("redeemed/revoked win over expiry", () => {
    expect(inviteStatus({ status: "redeemed", expires_at: past })).toBe("Redeemed");
    expect(inviteStatus({ redeemed_at: past, revoked_at: past, expires_at: past })).toBe("Redeemed");
  });

  it("handles missing fields safely", () => {
    expect(inviteStatus({})).toBe("Pending");
    expect(inviteStatus(null)).toBe("Pending");
  });
});
