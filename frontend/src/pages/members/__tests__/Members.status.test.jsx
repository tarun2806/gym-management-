import { describe, it, expect, vi, beforeEach } from "vitest";
import { render, screen, waitFor, within } from "@testing-library/react";

const memberList = vi.fn();
const inviteList = vi.fn();
const apiMock = vi.fn();

vi.mock("../../../contexts/OrganizationContext", () => ({
  useOrganization: () => ({ currentOrganization: { id: "org1", name: "Power Fitness" }, isLoading: false })
}));

vi.mock("../../../lib/services", () => ({
  memberService: {
    list: (...a) => memberList(...a),
    create: vi.fn(), update: vi.fn(), remove: vi.fn(),
    suspend: vi.fn(), reactivate: vi.fn(), subscribe: vi.fn(),
    unmapped: vi.fn().mockResolvedValue([])
  },
  memberInviteService: {
    list: (...a) => inviteList(...a),
    create: vi.fn(), revoke: vi.fn(), link: vi.fn(), resend: vi.fn(),
    createAccount: vi.fn(), preview: vi.fn()
  },
  trainerService: { list: vi.fn().mockResolvedValue([]) },
  planService: { list: vi.fn().mockResolvedValue([]) }
}));

vi.mock("../../../lib/api", () => ({
  api: (...a) => apiMock(...a),
  ApiError: class ApiError extends Error {}
}));

import Members from "../Members";

const statCard = (label) => screen.getByText(label, { selector: ".stat-label" }).closest(".stat-card");

describe("Members — account_status consistency", () => {
  beforeEach(() => {
    memberList.mockReset();
    inviteList.mockReset().mockResolvedValue([]);
    apiMock.mockReset().mockResolvedValue([]);
  });

  it("counts suspended members from account_status, not the legacy status label", async () => {
    // Production scenario: 4 members, all account_status=SUSPENDED.
    // Legacy labels deliberately disagree to prove they are ignored.
    memberList.mockResolvedValue([
      { id: "m1", name: "A", email: "a@x.com", membership_type: "Premium", status: "Active", account_status: "SUSPENDED", join_date: "2024-01-01" },
      { id: "m2", name: "B", email: "b@x.com", membership_type: "Basic", status: "Active", account_status: "SUSPENDED", join_date: "2024-01-02" },
      { id: "m3", name: "C", email: "c@x.com", membership_type: "VIP", status: "Suspended", account_status: "SUSPENDED", join_date: "2024-01-03" },
      { id: "m4", name: "D", email: "d@x.com", membership_type: "Basic", status: "Pending", account_status: "SUSPENDED", join_date: "2024-01-04" }
    ]);
    render(<Members />);
    await waitFor(() => expect(within(statCard("Total")).getByText("4")).toBeInTheDocument());
    expect(within(statCard("Active")).getByText("0")).toBeInTheDocument();
    expect(within(statCard("Suspended")).getByText("4")).toBeInTheDocument();
    expect(within(statCard("Pending")).getByText("0")).toBeInTheDocument();
    // Every row badge reads Suspended regardless of the legacy label.
    await waitFor(() => expect(screen.getAllByText("Suspended").length).toBeGreaterThanOrEqual(4));
  });

  it("counts active and pending accounts correctly", async () => {
    memberList.mockResolvedValue([
      { id: "m1", name: "A", email: "a@x.com", membership_type: "Basic", status: "Active", account_status: "ACTIVE", join_date: "2024-01-01" },
      { id: "m2", name: "B", email: "b@x.com", membership_type: "Premium", status: "Active", account_status: "PENDING", join_date: "2024-01-02" },
      { id: "m3", name: "C", email: "c@x.com", membership_type: "VIP", status: "Suspended", account_status: "SUSPENDED", join_date: "2024-01-03" }
    ]);
    render(<Members />);
    await waitFor(() => expect(within(statCard("Total")).getByText("3")).toBeInTheDocument());
    expect(within(statCard("Active")).getByText("1")).toBeInTheDocument();
    expect(within(statCard("Suspended")).getByText("1")).toBeInTheDocument();
    expect(within(statCard("Pending")).getByText("1")).toBeInTheDocument();
  });

  it("treats a member with no subscription and a historical plan label by account_status only", async () => {
    memberList.mockResolvedValue([
      { id: "m1", name: "Legacy", email: "l@x.com", membership_type: "VIP", plan_name: "VIP", status: "Active", account_status: "ACTIVE", plan_id: null, expiry_date: null, join_date: "2024-01-01" }
    ]);
    render(<Members />);
    await waitFor(() => expect(within(statCard("Active")).getByText("1")).toBeInTheDocument());
    expect(within(statCard("Suspended")).getByText("0")).toBeInTheDocument();
    // Historical plan label still renders in the membership column.
    expect(screen.getByText("VIP")).toBeInTheDocument();
  });
});
