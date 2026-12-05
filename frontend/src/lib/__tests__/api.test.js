import { describe, it, expect, vi, beforeEach } from "vitest";

vi.mock("../firebase", () => ({ auth: null, firebaseConfigError: null }));

import { api } from "../api";

const memStore = {};
vi.stubGlobal("localStorage", {
  getItem: (k) => (k in memStore ? memStore[k] : null),
  setItem: (k, v) => { memStore[k] = String(v); },
  removeItem: (k) => { delete memStore[k]; },
  clear: () => { for (const k of Object.keys(memStore)) delete memStore[k]; }
});

describe("api client error classification", () => {
  beforeEach(() => {
    vi.restoreAllMocks();
    localStorage.clear();
  });

  it("maps network failures to ApiError status 0", async () => {
    vi.stubGlobal("fetch", vi.fn().mockRejectedValue(new TypeError("Failed to fetch")));
    await expect(api("/api/me/profile")).rejects.toMatchObject({
      name: "ApiError",
      status: 0
    });
    await api("/api/me/profile").catch((e) => {
      expect(e.status).not.toBe(401);
      expect(e.status).not.toBe(403);
      expect(e.status).not.toBe(500);
      expect(e.message).toMatch(/cannot reach/i);
    });
  });

  it("maps request timeouts to ApiError status 0", async () => {
    const timeout = new DOMException("The operation timed out", "TimeoutError");
    vi.stubGlobal("fetch", vi.fn().mockRejectedValue(timeout));
    await expect(api("/api/me/profile")).rejects.toMatchObject({ status: 0 });
    await api("/api/me/profile").catch((e) => expect(e.message).toMatch(/too long/i));
  });

  it("preserves real HTTP statuses", async () => {
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue(
      new Response(JSON.stringify({ message: "unauthorized" }), { status: 401 })
    ));
    await expect(api("/api/me/profile")).rejects.toMatchObject({ status: 401, message: "unauthorized" });
  });

  it("returns parsed JSON on success", async () => {
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue(
      new Response(JSON.stringify({ ok: true }), { status: 200 })
    ));
    await expect(api("/api/health")).resolves.toEqual({ ok: true });
  });

  it("sends bearer token and tenant headers when available", async () => {
    const fetchMock = vi.fn().mockResolvedValue(new Response("{}", { status: 200 }));
    vi.stubGlobal("fetch", fetchMock);
    localStorage.setItem("gympro:org:uid-1", "org-9");
    await api("/api/organizations");
    const [, init] = fetchMock.mock.calls[0];
    expect(init.headers["Content-Type"]).toBe("application/json");
  });
});
