import { describe, it, expect, vi, beforeEach } from "vitest";
import { render, screen, act, waitFor } from "@testing-library/react";

const mocks = vi.hoisted(() => ({
  authStateCallbacks: [],
  fakeAuth: { currentUser: null }
}));

vi.mock("../../lib/firebase", () => ({
  auth: mocks.fakeAuth,
  firebaseConfigError: null
}));

vi.mock("firebase/auth", () => ({
  signInWithEmailAndPassword: vi.fn(),
  createUserWithEmailAndPassword: vi.fn(),
  signOut: vi.fn().mockResolvedValue(undefined),
  onAuthStateChanged: vi.fn((auth, cb) => {
    mocks.authStateCallbacks.push(cb);
    return () => {};
  }),
  GoogleAuthProvider: vi.fn(),
  signInWithPopup: vi.fn(),
  sendPasswordResetEmail: vi.fn(),
  sendEmailVerification: vi.fn()
}));

const apiMock = vi.fn();
vi.mock("../../lib/api", () => ({
  api: (...args) => apiMock(...args),
  ApiError: class ApiError extends Error {
    constructor(status, message) { super(message); this.status = status; }
  }
}));

import { AuthProvider, useAuth } from "../AuthContext";

const fbUser = (over = {}) => ({
  uid: "uid-1",
  email: "tarunshiva28@gmail.com",
  emailVerified: true,
  displayName: "Tarun",
  reload: vi.fn().mockResolvedValue(undefined),
  getIdToken: vi.fn().mockResolvedValue("tok"),
  getIdTokenResult: vi.fn().mockResolvedValue({}),
  ...over
});

const Probe = () => {
  const ctx = useAuth();
  return <output data-testid="probe">{JSON.stringify({
    authenticated: ctx.isAuthenticated,
    loading: ctx.isLoading,
    user: ctx.user && {
      role: ctx.user.role,
      platformAdmin: ctx.user.platformAdmin,
      profileError: ctx.user.profileError,
      email: ctx.user.email
    }
  })}</output>;
};

const renderAuth = () => render(<AuthProvider><Probe /></AuthProvider>);
const probe = () => JSON.parse(screen.getByTestId("probe").textContent);

describe("AuthContext identity resolution", () => {
  beforeEach(() => {
    mocks.authStateCallbacks.length = 0;
    apiMock.mockReset();
    mocks.fakeAuth.currentUser = null;
  });

  it("maps a platform admin from the backend profile", async () => {
    apiMock.mockResolvedValue({
      platform_admin: true, role: null, status: "active",
      email_verified: true, memberships: []
    });
    renderAuth();
    const user = fbUser();
    mocks.fakeAuth.currentUser = user;
    await act(async () => { mocks.authStateCallbacks[0](user); });
    await waitFor(() => expect(probe().authenticated).toBe(true));
    const p = probe();
    expect(p.user.platformAdmin).toBe(true);
    expect(p.user.role).toBe("platform_admin");
    expect(p.user.profileError).toBe(false);
  });

  it("dedupes concurrent auth-state events into a single profile fetch", async () => {
    apiMock.mockResolvedValue({ platform_admin: false, role: "member", status: "active", memberships: [] });
    renderAuth();
    const user = fbUser({ uid: "uid-2" });
    mocks.fakeAuth.currentUser = user;
    let resolveProfile;
    apiMock.mockImplementation(() => new Promise((r) => { resolveProfile = r; }));
    await act(async () => {
      mocks.authStateCallbacks[0](user);
      mocks.authStateCallbacks[0](user);
      mocks.authStateCallbacks[0](user);
    });
    const profileCalls = apiMock.mock.calls.filter(([p]) => p === "/api/me/profile");
    expect(profileCalls.length).toBe(1);
    await act(async () => { resolveProfile({ platform_admin: false, role: "member", status: "active", memberships: [] }); });
    await waitFor(() => expect(probe().authenticated).toBe(true));
  });

  it("flags profileError instead of silently defaulting when the backend is unreachable", async () => {
    apiMock.mockRejectedValue(new Error("Cannot reach the GymPro server"));
    renderAuth();
    const user = fbUser({ uid: "uid-3" });
    mocks.fakeAuth.currentUser = user;
    await act(async () => { mocks.authStateCallbacks[0](user); });
    await waitFor(() => expect(probe().authenticated).toBe(true));
    const p = probe();
    expect(p.user.profileError).toBe(true);
    // Only ONE profile attempt — no hidden retry doubling the stall.
    expect(apiMock.mock.calls.filter(([p]) => p === "/api/me/profile").length).toBe(1);
  });

  it("refreshProfile clears profileError once the backend recovers", async () => {
    apiMock.mockRejectedValueOnce(new Error("down"))
      .mockResolvedValue({ platform_admin: true, role: null, status: "active", email_verified: true, memberships: [] });
    let ctx;
    const Capture = () => { ctx = useAuth(); return null; };
    render(<AuthProvider><Capture /></AuthProvider>);
    const user = fbUser({ uid: "uid-4" });
    mocks.fakeAuth.currentUser = user;
    await act(async () => { mocks.authStateCallbacks[0](user); });
    await waitFor(() => expect(ctx.user?.profileError).toBe(true));
    await act(async () => { await ctx.refreshProfile(); });
    expect(ctx.user.profileError).toBe(false);
    expect(ctx.user.platformAdmin).toBe(true);
  });

  it("signs out disabled accounts resolved through mapUser", async () => {
    const { signInWithEmailAndPassword } = await import("firebase/auth");
    apiMock.mockResolvedValue({ platform_admin: false, role: "member", status: "suspended", email_verified: true, memberships: [] });
    const user = fbUser({ uid: "uid-5" });
    signInWithEmailAndPassword.mockResolvedValue({ user });
    let ctx;
    const Capture = () => { ctx = useAuth(); return null; };
    render(<AuthProvider><Capture /></AuthProvider>);
    const result = await act(async () => ctx.login("a@b.com", "pw"));
    expect(result.ok).toBe(false);
    expect(result.error).toMatch(/disabled/i);
    expect(ctx.isAuthenticated).toBe(false);
  });
});
