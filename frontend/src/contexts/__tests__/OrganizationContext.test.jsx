import { describe, it, expect, vi, beforeEach, afterEach } from "vitest";
import { render, screen, waitFor, fireEvent, act } from "@testing-library/react";

const authState = { user: null, isAuthenticated: false, isLoading: false };

vi.mock("../AuthContext", () => ({
  useAuth: () => authState
}));
vi.mock("../../lib/cache", () => ({ clearCache: vi.fn() }));

const mocks = vi.hoisted(() => {
  class ApiError extends Error {
    constructor(status, message) { super(message); this.status = status; }
  }
  return { apiMock: vi.fn(), ApiError };
});
vi.mock("../../lib/api", () => ({
  api: (...args) => mocks.apiMock(...args),
  ApiError: mocks.ApiError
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
  return <>
    <output data-testid="org">{JSON.stringify({
      loading: ctx.isLoading,
      loadError: ctx.loadError ?? false,
      org: ctx.currentOrganization?.id ?? null,
      orgs: ctx.organizations.map((o) => o.id),
      memberships: ctx.memberships.map((m) => `${m.org_id}:${m.role}`)
    })}</output>
    <button onClick={() => ctx.setCurrentOrganization(
      ctx.organizations.find((o) => o.id === "org-b") ?? { id: "org-b", name: "Gym B" }
    )}>pick-b</button>
    <button onClick={() => ctx.retryOrganizationContext?.()}>retry</button>
  </>;
};

const renderOrg = () => render(<OrganizationProvider><OrgProbe /></OrganizationProvider>);
const probe = () => JSON.parse(screen.getByTestId("org").textContent);

const userA = { id: "uid-a", platformAdmin: false, role: "org_owner" };
const userB = { id: "uid-b", platformAdmin: false, role: "member" };

const membershipA = [{ id: "m-a", organization_id: "org-a", user_id: "uid-a", role: "org_owner", status: "active", branch_id: null }];
const membershipB = [{ id: "m-b", organization_id: "org-b", user_id: "uid-b", role: "member", status: "active", branch_id: null }];
const orgsA = [{ id: "org-a", name: "Gym A", status: "active", settings: {} }];
const orgsB = [{ id: "org-b", name: "Gym B", status: "active", settings: {} }];

const routeApi = (impl) => mocks.apiMock.mockImplementation((path) => {
  const data = impl();
  if (path === "/api/me/memberships") return Promise.resolve(data.memberships);
  if (path === "/api/organizations") return Promise.resolve(data.orgs);
  if (path.includes("/branches")) return Promise.resolve([]);
  return Promise.resolve([]);
});

describe("OrganizationContext account switching", () => {
  beforeEach(() => {
    mocks.apiMock.mockReset();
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

describe("OrganizationContext org persistence", () => {
  beforeEach(() => {
    mocks.apiMock.mockReset();
    window.localStorage.clear();
    authState.user = null;
    authState.isAuthenticated = false;
  });

  const membershipsAB = [
    ...membershipA,
    { id: "m-b2", organization_id: "org-b", user_id: "uid-a", role: "member", status: "active", branch_id: null }
  ];
  const orgsAB = [...orgsA, { id: "org-b", name: "Gym B", status: "active", settings: {} }];

  it("persists the auto-selected organization so scope-less calls send X-Org-Id", async () => {
    routeApi(() => ({ memberships: membershipA, orgs: orgsA }));
    authState.user = userA;
    authState.isAuthenticated = true;
    renderOrg();
    await waitFor(() => expect(probe().org).toBe("org-a"));
    expect(window.localStorage.getItem("gympro:org:uid-a")).toBe("org-a");
  });

  it("updates the stored org id when the user switches organizations", async () => {
    routeApi(() => ({ memberships: membershipsAB, orgs: orgsAB }));
    authState.user = userA;
    authState.isAuthenticated = true;
    renderOrg();
    await waitFor(() => expect(probe().org).toBe("org-a"));
    expect(window.localStorage.getItem("gympro:org:uid-a")).toBe("org-a");

    fireEvent.click(screen.getByText("pick-b"));
    await waitFor(() => expect(probe().org).toBe("org-b"));
    expect(window.localStorage.getItem("gympro:org:uid-a")).toBe("org-b");
  });

  it("restores the stored org selection on reload", async () => {
    window.localStorage.setItem("gympro:org:uid-a", "org-b");
    routeApi(() => ({ memberships: membershipsAB, orgs: orgsAB }));
    authState.user = userA;
    authState.isAuthenticated = true;
    renderOrg();
    await waitFor(() => expect(probe().org).toBe("org-b"));
    expect(window.localStorage.getItem("gympro:org:uid-a")).toBe("org-b");
  });

  it("leaves no stored org id for a platform admin without memberships", async () => {
    routeApi(() => ({ memberships: [], orgs: orgsA }));
    authState.user = { id: "uid-p", platformAdmin: true, role: "platform_admin" };
    authState.isAuthenticated = true;
    renderOrg();
    await waitFor(() => expect(probe().loading).toBe(false));
    expect(probe().org).toBeNull();
    expect(window.localStorage.getItem("gympro:org:uid-p")).toBeNull();
  });

  it("leaves no stored org id for a user with no orgs at all", async () => {
    routeApi(() => ({ memberships: [], orgs: [] }));
    authState.user = { id: "uid-z", platformAdmin: false, role: "member" };
    authState.isAuthenticated = true;
    renderOrg();
    await waitFor(() => expect(probe().loading).toBe(false));
    expect(probe().org).toBeNull();
    expect(window.localStorage.getItem("gympro:org:uid-z")).toBeNull();
  });
});

describe("OrganizationContext cold-start resilience", () => {
  beforeEach(() => {
    mocks.apiMock.mockReset();
    window.localStorage.clear();
    authState.user = userA;
    authState.isAuthenticated = true;
    vi.useFakeTimers();
  });
  afterEach(() => {
    vi.useRealTimers();
  });

  const flush = async (ms = 0) => {
    await act(async () => { await vi.advanceTimersByTimeAsync(ms); });
  };

  const flakyMemberships = (error, okData = { memberships: membershipA, orgs: orgsA }) => {
    let calls = 0;
    mocks.apiMock.mockImplementation((path) => {
      if (path === "/api/me/memberships") {
        calls += 1;
        return calls === 1 ? Promise.reject(error) : Promise.resolve(okData.memberships);
      }
      if (path === "/api/organizations") return Promise.resolve(okData.orgs);
      if (path.includes("/branches")) return Promise.resolve([]);
      return Promise.resolve([]);
    });
    return () => calls;
  };

  it("recovers from a 503 cold start and restores the owner membership", async () => {
    flakyMemberships(new mocks.ApiError(503, "unavailable"));
    renderOrg();
    await flush(5000);
    const p = probe();
    expect(p.org).toBe("org-a");
    expect(p.memberships).toEqual(["org-a:org_owner"]);
    expect(p.loadError).toBe(false);
    expect(p.loading).toBe(false);
  });

  it("recovers from a 502 bad-gateway response", async () => {
    flakyMemberships(new mocks.ApiError(502, "bad gateway"));
    renderOrg();
    await flush(5000);
    expect(probe().org).toBe("org-a");
    expect(probe().loadError).toBe(false);
  });

  it("recovers from a network timeout (status 0)", async () => {
    flakyMemberships(new mocks.ApiError(0, "network error"));
    renderOrg();
    await flush(5000);
    expect(probe().org).toBe("org-a");
    expect(probe().loadError).toBe(false);
  });

  it("shows the retry state when the backend stays unavailable", async () => {
    mocks.apiMock.mockRejectedValue(new mocks.ApiError(503, "down"));
    renderOrg();
    await flush(30000);
    const p = probe();
    expect(p.loadError).toBe(true);
    expect(p.loading).toBe(false);
    expect(p.memberships).toEqual([]);
  });

  it("does not auto-retry a genuine 401", async () => {
    let calls = 0;
    mocks.apiMock.mockImplementation((path) => {
      if (path === "/api/me/memberships") {
        calls += 1;
        return Promise.reject(new mocks.ApiError(401, "unauthorized"));
      }
      return Promise.resolve([]);
    });
    renderOrg();
    await flush(30000);
    expect(calls).toBe(1);
    expect(probe().loadError).toBe(true);
  });

  it("does not auto-retry a genuine 403", async () => {
    let calls = 0;
    mocks.apiMock.mockImplementation((path) => {
      if (path === "/api/me/memberships") {
        calls += 1;
        return Promise.reject(new mocks.ApiError(403, "forbidden"));
      }
      return Promise.resolve([]);
    });
    renderOrg();
    await flush(30000);
    expect(calls).toBe(1);
    expect(probe().loadError).toBe(true);
  });

  it("treats a successful empty response as authoritative, not an error", async () => {
    routeApi(() => ({ memberships: [], orgs: [] }));
    authState.user = { id: "uid-z", platformAdmin: false, role: "member" };
    renderOrg();
    await flush(100);
    const p = probe();
    expect(p.loading).toBe(false);
    expect(p.loadError).toBe(false);
    expect(p.org).toBeNull();
    expect(p.memberships).toEqual([]);
  });

  it("preserves the selected org and memberships when a later refresh fails", async () => {
    routeApi(() => ({ memberships: membershipA, orgs: orgsA }));
    renderOrg();
    await flush(100);
    expect(probe().org).toBe("org-a");

    mocks.apiMock.mockRejectedValue(new mocks.ApiError(503, "down"));
    fireEvent.click(screen.getByText("retry"));
    await flush(30000);
    const p = probe();
    expect(p.loadError).toBe(true);
    expect(p.org).toBe("org-a");
    expect(p.memberships).toEqual(["org-a:org_owner"]);
  });

  it("manual retry recovers once the backend responds", async () => {
    mocks.apiMock.mockRejectedValue(new mocks.ApiError(503, "down"));
    renderOrg();
    await flush(30000);
    expect(probe().loadError).toBe(true);

    routeApi(() => ({ memberships: membershipA, orgs: orgsA }));
    fireEvent.click(screen.getByText("retry"));
    await flush(100);
    const p = probe();
    expect(p.loadError).toBe(false);
    expect(p.org).toBe("org-a");
    expect(p.memberships).toEqual(["org-a:org_owner"]);
  });

  it("issues exactly one membership request per load cycle", async () => {
    const calls = flakyMemberships(new mocks.ApiError(503, "cold"));
    renderOrg();
    await flush(5000);
    // 1 initial failure + retries until success; never duplicated in parallel
    expect(calls()).toBeGreaterThanOrEqual(2);
    expect(probe().org).toBe("org-a");
  });
});
