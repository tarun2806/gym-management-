import { describe, it, expect } from "vitest";
import { resolveHomeTarget } from "../homeRouting";

const admin = { platformAdmin: true, role: "platform_admin", profileError: false };
const owner = { platformAdmin: false, role: "org_owner", profileError: false };
const member = { platformAdmin: false, role: "member", profileError: false };

describe("resolveHomeTarget", () => {
  it("routes platform admin with no org to the platform console", () => {
    expect(resolveHomeTarget({ user: admin, memberships: [], orgId: null })).toBe("platform");
  });

  it("never falls through to member_portal when the profile is degraded", () => {
    const degradedAdmin = { platformAdmin: false, role: "member", profileError: true };
    expect(resolveHomeTarget({ user: degradedAdmin, memberships: [], orgId: null })).toBe("unavailable");
  });

  it("routes org owner to the management dashboard via membership", () => {
    const memberships = [{ org_id: "org-1", role: "org_owner" }];
    expect(resolveHomeTarget({ user: owner, memberships, orgId: "org-1" })).toBe("dashboard");
  });

  it("routes genuine members to the member portal", () => {
    const memberships = [{ org_id: "org-1", role: "member" }];
    expect(resolveHomeTarget({ user: member, memberships, orgId: "org-1" })).toBe("member_portal");
  });

  it("missing membership does not grant management access", () => {
    expect(resolveHomeTarget({ user: owner, memberships: [], orgId: null })).toBe("member_portal");
    expect(resolveHomeTarget({ user: member, memberships: null, orgId: "org-x" })).toBe("member_portal");
  });

  it("platform admin who selected an org where they hold a member role sees that org's view", () => {
    const memberships = [{ org_id: "org-1", role: "member" }];
    expect(resolveHomeTarget({ user: admin, memberships, orgId: "org-1" })).toBe("member_portal");
  });

  it("platform admin flag alone is enough even if role field is stale", () => {
    const stale = { platformAdmin: true, role: "member", profileError: false };
    expect(resolveHomeTarget({ user: stale, memberships: [], orgId: null })).toBe("platform");
  });

  it("routes a trainer membership to the management dashboard target", () => {
    const memberships = [{ org_id: "org-1", role: "trainer" }];
    const trainer = { platformAdmin: false, role: "trainer", profileError: false };
    expect(resolveHomeTarget({ user: trainer, memberships, orgId: "org-1" })).toBe("dashboard");
  });

  it("platform admin with a real org_owner membership routes to the dashboard", () => {
    const memberships = [{ org_id: "org-1", role: "org_owner" }];
    expect(resolveHomeTarget({ user: admin, memberships, orgId: "org-1" })).toBe("dashboard");
  });

  it("platform admin viewing an org they do not belong to gets no tenant role", () => {
    const memberships = [{ org_id: "org-1", role: "org_owner" }];
    // Selected org-2 has no membership → platform scope, never owner rights.
    expect(resolveHomeTarget({ user: admin, memberships, orgId: "org-2" })).toBe("platform");
  });
});
