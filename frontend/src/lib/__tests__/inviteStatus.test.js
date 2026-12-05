import { describe, it, expect } from "vitest";
import { inviteStatus, inviteFilterCounts, filterInvitations } from "../inviteStatus";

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

describe("invite filters", () => {
  const rows = [
    { id: "1", status: "pending", expires_at: future },
    { id: "2", status: "redeemed", expires_at: future },
    { id: "3", status: "revoked", expires_at: future },
    { id: "4", status: "expired", expires_at: past },
    { id: "5", redeemed_at: past, expires_at: future } // legacy shape
  ];

  it("counts each status plus all", () => {
    expect(inviteFilterCounts(rows)).toEqual({ pending: 1, redeemed: 2, revoked: 1, expired: 1, all: 5 });
  });

  it("filters without mutating the source array", () => {
    expect(filterInvitations(rows, "pending").map((r) => r.id)).toEqual(["1"]);
    expect(filterInvitations(rows, "redeemed").map((r) => r.id)).toEqual(["2", "5"]);
    expect(filterInvitations(rows, "revoked").map((r) => r.id)).toEqual(["3"]);
    expect(filterInvitations(rows, "expired").map((r) => r.id)).toEqual(["4"]);
    expect(filterInvitations(rows, "all")).toHaveLength(5);
    expect(filterInvitations(rows, "bogus")).toHaveLength(1); // falls back to pending
    expect(rows).toHaveLength(5);
  });
});
