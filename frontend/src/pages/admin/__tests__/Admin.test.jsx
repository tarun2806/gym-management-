import { describe, it, expect, vi, beforeEach } from "vitest";
import { render, screen, waitFor, fireEvent } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";

const apiMock = vi.fn();
vi.mock("../../../lib/api", () => {
  class ApiError extends Error {
    constructor(status, message) {
      super(message);
      this.status = status;
    }
  }
  return {
    api: (...a) => apiMock(...a),
    ApiError
  };
});

vi.mock("../../../contexts/AuthContext", () => ({
  useAuth: () => ({ user: { uid: "u1", username: "Owner", email: "o@gym.com" }, logout: vi.fn() })
}));
vi.mock("../../../contexts/OrganizationContext", () => ({
  useOrganization: () => ({
    hasPermission: () => true,
    memberships: [{ org_id: "o1", role: "org_owner", status: "active" }],
    currentOrganization: { id: "o1", name: "Power Fitness" }
  })
}));
vi.mock("../../../lib/firebase", () => ({ firebaseConfig: {} }));
vi.mock("firebase/app", () => ({ initializeApp: vi.fn(() => ({})), deleteApp: vi.fn() }));
vi.mock("firebase/auth", () => ({
  getAuth: vi.fn(() => ({})),
  createUserWithEmailAndPassword: vi.fn(),
  signOut: vi.fn()
}));
vi.mock("../../../lib/services", () => ({
  memberInviteService: {
    list: vi.fn().mockResolvedValue([]),
    createAccount: vi.fn(),
    resend: vi.fn(),
    revoke: vi.fn()
  }
}));
vi.mock("../../../lib/audit", () => ({ logAudit: vi.fn().mockResolvedValue(undefined) }));
vi.mock("../../../utils/export", () => ({ exportToJson: vi.fn() }));

import Admin from "../Admin";
import { ApiError } from "../../../lib/api";

const renderAdmin = () => render(<MemoryRouter><Admin /></MemoryRouter>);

const okApi = (url) => {
  const u = String(url ?? "");
  if (u === "/api/admin/users") {
    return Promise.resolve([
      { id: "u1", username: "Owner", email: "o@gym.com", role: "org_owner", created_at: "2026-01-01" },
      // Firebase-provisioned member account with no username — the prod crash case.
      { id: "u2", username: null, email: "member@gym.com", role: "member", created_at: "2026-01-02" }
    ]);
  }
  if (u === "/api/admin/logs") return Promise.resolve([]);
  if (u.startsWith("/api/member-invitations")) return Promise.resolve([]);
  return Promise.resolve([]);
};

describe("Admin page", () => {
  beforeEach(() => apiMock.mockReset());

  it("renders the user list when a member account has no username", async () => {
    apiMock.mockImplementation(okApi);
    renderAdmin();
    // Users live on the "Users" tab — the dashboard is the default view.
    fireEvent.click(await screen.findByRole("button", { name: /^users$/i }));
    // Name falls back to email and the email line repeats it — expect ≥1.
    await waitFor(() => expect(screen.getAllByText("member@gym.com").length).toBeGreaterThan(0));
    expect(screen.getByText("Owner")).toBeInTheDocument();
    // Falls back to email as display name — no crash, no "Unknown user" for this row.
    expect(screen.queryByText("Something went wrong")).not.toBeInTheDocument();
  });

  it("shows an error state with retry when the users request fails", async () => {
    apiMock.mockImplementation((url) => {
      if (url === "/api/admin/users") return Promise.reject(new ApiError(500, "boom"));
      return okApi(url);
    });
    renderAdmin();
    await waitFor(() => expect(screen.getByText(/failed to load users/i)).toBeInTheDocument());
    const callsBefore = apiMock.mock.calls.filter(([u]) => u === "/api/admin/users").length;
    fireEvent.click(screen.getByRole("button", { name: /^retry$/i }));
    await waitFor(() => expect(
      apiMock.mock.calls.filter(([u]) => u === "/api/admin/users").length
    ).toBeGreaterThan(callsBefore));
  });
});
