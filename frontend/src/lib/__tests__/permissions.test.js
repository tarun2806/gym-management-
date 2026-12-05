import { describe, it, expect } from "vitest";
import {
  MANAGEMENT_ROLES,
  ROLE_CAPABILITIES,
  roleHas,
  assignableRoles,
  normalizeRole,
  resolveOrgRole
} from "../permissions";
const ALL_ROLES = ["org_owner", "org_admin", "branch_manager", "staff", "trainer", "member"];
describe("ROLE_CAPABILITIES", () => {
  it("defines a capability list for every Role in the domain model", () => {
    for (const role of ALL_ROLES) {
      expect(ROLE_CAPABILITIES[role]).toBeInstanceOf(Array);
    }
  });
  it("org_owner and org_admin hold all operational capabilities", () => {
    const ownerCaps = new Set(ROLE_CAPABILITIES.org_owner);
    const adminCaps = new Set(ROLE_CAPABILITIES.org_admin);
    const coreCaps = [
      "dashboard",
      "members.view",
      "members.create",
      "trainers.view",
      "trainers.create",
      "attendance",
      "classes",
      "workouts",
      "diet",
      "equipment.view",
      "equipment.manage",
      "plans",
      "payments",
      "reports",
      "settings.gym"
    ];
    for (const cap of coreCaps) {
      expect(ownerCaps.has(cap)).toBe(true);
      expect(adminCaps.has(cap)).toBe(true);
    }
    expect(ownerCaps.has("organizations.view")).toBe(true);
    expect(ownerCaps.has("organizations.manage")).toBe(true);
    expect(ownerCaps.has("branches.view")).toBe(true);
    expect(ownerCaps.has("branches.create")).toBe(true);
    expect(ownerCaps.has("branches.manage")).toBe(true);
    expect(adminCaps.has("organizations.view")).toBe(true);
    expect(adminCaps.has("branches.view")).toBe(true);
    expect(adminCaps.has("branches.create")).toBe(true);
    expect(adminCaps.has("branches.manage")).toBe(true);
  });
  it("staff capabilities are a strict subset of branch_manager capabilities", () => {
    const staff = new Set(ROLE_CAPABILITIES.staff);
    const manager = new Set(ROLE_CAPABILITIES.branch_manager);
    for (const cap of staff) {
      expect(manager.has(cap)).toBe(true);
    }
    expect(manager.size).toBeGreaterThan(staff.size);
  });
  it("branch_manager capabilities are a strict subset of org_admin capabilities", () => {
    const manager = new Set(ROLE_CAPABILITIES.branch_manager);
    const admin = new Set(ROLE_CAPABILITIES.org_admin);
    for (const cap of manager) {
      expect(admin.has(cap)).toBe(true);
    }
    expect(admin.size).toBeGreaterThan(manager.size);
  });
  it("member has only dashboard access", () => {
    expect(ROLE_CAPABILITIES.member).toEqual(["dashboard"]);
  });
  it("staff cannot reach privileged admin surfaces", () => {
    const staff = new Set(ROLE_CAPABILITIES.staff);
    expect(staff.has("admin")).toBe(false);
    expect(staff.has("payments")).toBe(false);
    expect(staff.has("reports")).toBe(false);
    expect(staff.has("settings.gym")).toBe(false);
    expect(staff.has("plans")).toBe(false);
    expect(staff.has("workouts")).toBe(false);
    expect(staff.has("diet")).toBe(false);
    expect(staff.has("equipment.manage")).toBe(false);
    expect(staff.has("trainers.create")).toBe(false);
  });
  it("branch_manager cannot reach admin-panel-only surfaces (admin, payments, reports)", () => {
    const manager = new Set(ROLE_CAPABILITIES.branch_manager);
    expect(manager.has("admin")).toBe(false);
    expect(manager.has("payments")).toBe(false);
    expect(manager.has("reports")).toBe(false);
  });
});
describe("roleHas", () => {
  it("returns true for every valid (role, capability) pair", () => {
    for (const role of ALL_ROLES) {
      for (const cap of ROLE_CAPABILITIES[role]) {
        expect(roleHas(role, cap)).toBe(true);
      }
    }
  });
  it("returns false for a capability the role does not hold", () => {
    expect(roleHas("staff", "admin")).toBe(false);
    expect(roleHas("member", "payments")).toBe(false);
    expect(roleHas("branch_manager", "reports")).toBe(false);
  });
  it("returns false for undefined / missing role (signed out)", () => {
    expect(roleHas(void 0, "dashboard")).toBe(false);
  });
});
describe("assignableRoles", () => {
  it("org_owner can assign every role including another org_owner", () => {
    const result = assignableRoles("org_owner");
    for (const role of ALL_ROLES) {
      expect(result).toContain(role);
    }
  });
  it("org_admin can assign org_admin and below, but never org_owner", () => {
    const result = assignableRoles("org_admin");
    expect(result).not.toContain("org_owner");
    expect(result).toContain("org_admin");
    expect(result).toContain("branch_manager");
    expect(result).toContain("staff");
    expect(result).toContain("trainer");
    expect(result).toContain("member");
  });
  it("branch_manager can assign branch_manager, staff, trainer, member \u2014 never org_admin or org_owner", () => {
    const result = assignableRoles("branch_manager");
    expect(result).not.toContain("org_owner");
    expect(result).not.toContain("org_admin");
    expect(result).toEqual(["branch_manager", "staff", "trainer", "member"]);
  });
  it("staff cannot assign any role (no self-promotion path)", () => {
    expect(assignableRoles("staff")).toEqual([]);
  });
  it("trainer cannot assign any role", () => {
    expect(assignableRoles("trainer")).toEqual([]);
  });
  it("member cannot assign any role", () => {
    expect(assignableRoles("member")).toEqual([]);
  });
  it("undefined role cannot assign any role", () => {
    expect(assignableRoles(void 0)).toEqual([]);
  });
  it("platform_admin is never an assignable organization role", () => {
    for (const role of ["platform_admin", "org_owner", "org_admin", "branch_manager", "staff", "member"]) {
      expect(assignableRoles(role)).not.toContain("platform_admin");
    }
    expect(assignableRoles("platform_admin")).toEqual([]);
  });
});
describe("normalizeRole", () => {
  it("passes canonical org roles through", () => {
    for (const role of ["org_owner", "org_admin", "branch_manager", "staff", "trainer", "member"]) {
      expect(normalizeRole(role)).toBe(role);
    }
  });
  it("never resolves platform_admin to an organization role", () => {
    // platform_admin is a platform-level flag, not a membership role — it
    // must fail closed to member rather than imply org permissions.
    expect(normalizeRole("platform_admin")).toBe("member");
  });
  it("maps legacy role strings to canonical roles", () => {
    expect(normalizeRole("user")).toBe("member");
    expect(normalizeRole("owner")).toBe("org_owner");
    expect(normalizeRole("admin")).toBe("org_admin");
    expect(normalizeRole("manager")).toBe("branch_manager");
  });
  it("returns null for empty input and member for unknown roles (fail closed)", () => {
    expect(normalizeRole(null)).toBeNull();
    expect(normalizeRole("")).toBeNull();
    expect(normalizeRole("superuser")).toBe("member");
  });
});
describe("resolveOrgRole", () => {
  const memberships = [
    { org_id: "org-a", role: "org_owner" },
    { org_id: "org-b", role: "member" },
    { org_id: "org-c", role: "user" }
  ];
  it("returns the selected org's role, not the global maximum", () => {
    expect(resolveOrgRole(memberships, "org-b")).toBe("member");
    expect(resolveOrgRole(memberships, "org-a")).toBe("org_owner");
  });
  it("normalizes legacy roles from membership rows", () => {
    expect(resolveOrgRole(memberships, "org-c")).toBe("member");
  });
  it("returns null when the user has no membership in the selected org", () => {
    expect(resolveOrgRole(memberships, "org-x")).toBeNull();
    expect(resolveOrgRole([], "org-a")).toBeNull();
    expect(resolveOrgRole(null, "org-a")).toBeNull();
  });
  it("platform_admin is never an organization role — flag alone grants nothing", () => {
    // A platform admin with no membership gets null (no org permissions);
    // a real org_owner membership resolves to org_owner instead.
    expect(resolveOrgRole([], "org-x")).toBeNull();
    expect(resolveOrgRole([{ org_id: "org-x", role: "org_owner" }], "org-x")).toBe("org_owner");
    expect(roleHas(resolveOrgRole([], "org-x"), "organizations.manage")).toBe(false);
    expect(roleHas(resolveOrgRole([{ org_id: "org-x", role: "org_owner" }], "org-x"), "organizations.manage")).toBe(true);
  });
});
describe("roleHas with legacy roles", () => {
  it("treats legacy 'user' as member — no management capabilities", () => {
    expect(roleHas("user", "dashboard")).toBe(true);
    expect(roleHas("user", "members.view")).toBe(false);
    expect(roleHas("user", "payments")).toBe(false);
    expect(roleHas("user", "admin")).toBe(false);
  });
});
describe("MANAGEMENT_ROLES", () => {
  it("excludes member and platform_admin so neither reaches the tenant dashboard", () => {
    expect(MANAGEMENT_ROLES.has("member")).toBe(false);
    expect(MANAGEMENT_ROLES.has("platform_admin")).toBe(false);
    for (const role of ["org_owner", "org_admin", "branch_manager", "staff", "trainer"]) {
      expect(MANAGEMENT_ROLES.has(role)).toBe(true);
    }
  });
});
