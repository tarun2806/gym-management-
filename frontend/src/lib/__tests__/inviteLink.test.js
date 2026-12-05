import { describe, it, expect } from "vitest";
import { buildInviteLink } from "../inviteLink";

describe("buildInviteLink", () => {
  it("builds a hash-route login URL on the current origin", () => {
    const link = buildInviteLink("gympro_mem_abc123");
    expect(link).toBe(`${window.location.origin}/#/login?mode=member&token=gympro_mem_abc123`);
  });

  it("never contains localhost when origin is a deployed domain", () => {
    // jsdom origin is http://localhost:3000 — simulate deployed origin by
    // checking the function uses window.location.origin, not a hardcoded host.
    const link = buildInviteLink("tok");
    expect(link.startsWith(window.location.origin)).toBe(true);
    expect(link).not.toContain("5173");
  });

  it("URL-encodes the token", () => {
    const link = buildInviteLink("tok en/+?");
    expect(link).toContain("token=tok%20en%2F%2B%3F");
  });
});
