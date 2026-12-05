import { describe, it, expect, vi, beforeEach } from "vitest";
import { render, screen, waitFor } from "@testing-library/react";

const authState = { user: null, isAuthenticated: false, isLoading: false };

vi.mock("../AuthContext", () => ({
  useAuth: () => authState
}));
vi.mock("../../lib/cache", () => ({ clearCache: vi.fn() }));

const apiMock = vi.fn();
vi.mock("../../lib/api", () => ({
  api: (...args) => apiMock(...args)
}));

import { OrganizationProvider, useOrganization } from "../OrganizationContext";

const memStore = {};
vi.stubGlobal("localStorage", {
  getItem: (k) => (k in memStore ? memStore[k] : null),
  setItem: (k, v) => { memStore[k] = String(v); },
  removeItem: (k) => { delete memStore[k]; },
  clear: () => { for (const k of Object.keys(memStore)) delete memStore[k]; }
});

const OrgProbe = () => {
  const ctx = useOrganization();
  return <output data-testid="org">{JSON.stringify({
    loading: ctx.isLoading,
    org: ctx.currentOrganization?.id ?? null,
    orgs: ctx.organizations.map((o) => o.id),
    memberships: ctx.memberships.map((m) => `${m.org_id}:${m.role}`)
  })}</output>;
};

const renderOrg = () => render(<OrganizationProvider><OrgProbe /></OrganizationProvider>);
const probe = () => JSON.parse(screen.getByTestId("org").textContent);

const userA = { id: "uid-a", platformAdmin: false, role: "org_owner" };
const userB = { id: "uid-b", platformAdmin: false, role: "member" };

const membershipA = [{ id: "m-a", organization_id: "org-a", user_id: "uid-a", role: "org_owner", status: "active", branch_id: null }];
const membershipB = [{ id: "m-b", organization_id: "org-b", user_id: "uid-b", role: "member", status: "active", branch_id: null }];
const orgsA = [{ id: "org-a", name: "Gym A", status: "active", settings: {} }];
const orgsB = [{ id: "org-b", name: "Gym B", status: "active", settings: {} }];

const routeApi = (impl) => apiMock.mockImplementation((path) => {
  const data = impl();
  if (path === "/api/me/memberships") return Promise.resolve(data.memberships);
  if (path === "/api/organizations") return Promise.resolve(data.orgs);
  if (path.includes("/branches")) return Promise.resolve([]);
  return Promise.resolve([]);
});

describe("OrganizationContext account switching", () => {
  beforeEach(() => {
    apiMock.mockReset();
    window.localStorage.clear();
    authState.user = null;
    authState.isAuthenticated = false;
  });

  it("isolates tenant state when the signed-in account changes", async () => {
    let current = { memberships: membershipA, orgs: orgsA };
    routeApi(() => current);
    authState.user = userA;
    authState.isAuthenticated = true;
    const { rerender } = renderOrg();
    await waitFor(() => expect(probe().org).toBe("org-a"));
    expect(probe().memberships).toEqual(["org-a:org_owner"]);

    // Switch accounts without an intervening logout render.
    current = { memberships: membershipB, orgs: orgsB };
    authState.user = userB;
    rerender(<OrganizationProvider><OrgProbe /></OrganizationProvider>);

    await waitFor(() => expect(probe().org).toBe("org-b"));
    const p = probe();
    expect(p.orgs).toEqual(["org-b"]);
    expect(p.memberships).toEqual(["org-b:member"]);
    expect(p.org).not.toBe("org-a");
  });

  it("clears tenant state on logout", async () => {
    routeApi(() => ({ memberships: membershipA, orgs: orgsA }));
    authState.user = userA;
    authState.isAuthenticated = true;
    const { rerender } = renderOrg();
    await waitFor(() => expect(probe().org).toBe("org-a"));

    authState.user = null;
    authState.isAuthenticated = false;
    rerender(<OrganizationProvider><OrgProbe /></OrganizationProvider>);
    await waitFor(() => expect(probe().org).toBeNull());
    expect(probe().orgs).toEqual([]);
    expect(probe().memberships).toEqual([]);
  });
});
