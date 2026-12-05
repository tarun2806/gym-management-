import { describe, it, expect, vi, beforeEach } from "vitest";

vi.mock("../firebase", () => ({
  auth: { currentUser: { uid: "uid-1", getIdToken: async () => "token-1" } },
  firebaseConfigError: null
}));

import { api } from "../api";

const memStore = {};
vi.stubGlobal("localStorage", {
  getItem: (k) => (k in memStore ? memStore[k] : null),
  setItem: (k, v) => { memStore[k] = String(v); },
  removeItem: (k) => { delete memStore[k]; },
  clear: () => { for (const k of Object.keys(memStore)) delete memStore[k]; }
});

const okResponse = () => new Response("{}", { status: 200, headers: { "Content-Type": "application/json" } });
const sentHeaders = (fetchMock) => fetchMock.mock.calls.at(-1)[1].headers;

describe("api tenant headers", () => {
  beforeEach(() => {
    vi.restoreAllMocks();
    localStorage.clear();
  });

  it("sends X-Org-Id from an explicit scope (attendance checkout path)", async () => {
    const fetchMock = vi.fn().mockResolvedValue(okResponse());
    vi.stubGlobal("fetch", fetchMock);
    await api("/api/attendance/a1/check-out", { method: "POST", scope: { orgId: "org-1" } });
    const headers = sentHeaders(fetchMock);
    expect(headers["X-Org-Id"]).toBe("org-1");
    expect(headers["Authorization"]).toBe("Bearer token-1");
  });

  it("falls back to the persisted org id when scope is omitted", async () => {
    const fetchMock = vi.fn().mockResolvedValue(okResponse());
    vi.stubGlobal("fetch", fetchMock);
    localStorage.setItem("gympro:org:uid-1", "org-9");
    await api("/api/attendance/a1/check-out", { method: "POST" });
    expect(sentHeaders(fetchMock)["X-Org-Id"]).toBe("org-9");
  });

  it("omits X-Org-Id when no org context exists — backend returns a useful 400", async () => {
    const fetchMock = vi.fn().mockResolvedValue(okResponse());
    vi.stubGlobal("fetch", fetchMock);
    await api("/api/attendance/a1/check-out", { method: "POST" });
    expect(sentHeaders(fetchMock)["X-Org-Id"]).toBeUndefined();
  });

  it("explicit scope wins over a stale stored org id", async () => {
    const fetchMock = vi.fn().mockResolvedValue(okResponse());
    vi.stubGlobal("fetch", fetchMock);
    localStorage.setItem("gympro:org:uid-1", "org-stale");
    await api("/api/members", { scope: { orgId: "org-current" } });
    expect(sentHeaders(fetchMock)["X-Org-Id"]).toBe("org-current");
  });
});
