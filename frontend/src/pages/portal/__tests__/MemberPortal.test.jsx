import { describe, it, expect, vi } from "vitest";
import { render, screen, waitFor } from "@testing-library/react";

vi.mock("../../../contexts/AuthContext", () => ({
  useAuth: () => ({ user: { id: "u1", email: "m@gym.com" } })
}));
vi.mock("../../../contexts/OrganizationContext", () => ({
  useOrganization: () => ({ currentOrganization: { name: "Power Fitness" }, currentBranch: null })
}));

const memberMock = vi.fn();
vi.mock("../../../lib/services", () => ({
  memberPortalService: {
    member: (...a) => memberMock(...a),
    attendance: vi.fn().mockRejectedValue(new Error("skip")),
    payments: vi.fn().mockRejectedValue(new Error("skip")),
    invoices: vi.fn().mockRejectedValue(new Error("skip")),
    workoutPlans: vi.fn().mockRejectedValue(new Error("skip")),
    dietPlans: vi.fn().mockRejectedValue(new Error("skip")),
    classes: vi.fn().mockRejectedValue(new Error("skip")),
    classBookings: vi.fn().mockRejectedValue(new Error("skip")),
    bookClass: vi.fn(),
    cancelBooking: vi.fn()
  }
}));

import MemberPortal from "../MemberPortal";
import { ApiError } from "../../../lib/api";

describe("MemberPortal error classification", () => {
  

  it("shows a reachable-server message for network failure (status 0), not 'Failed to fetch'", async () => {
    memberMock.mockImplementation(() => Promise.reject(new ApiError(0, "Cannot reach the GymPro server. Check your connection and try again.")));
    render(<MemberPortal />);
    await waitFor(() => expect(screen.getByText(/cannot reach the gympro server/i)).toBeInTheDocument());
    expect(screen.queryByText(/failed to fetch/i)).not.toBeInTheDocument();
  });

  it("shows session-expired for 401", async () => {
    memberMock.mockImplementation(() => Promise.reject(new ApiError(401, "unauthorized")));
    render(<MemberPortal />);
    await waitFor(() => expect(screen.getByText(/session has expired/i)).toBeInTheDocument());
  });

  it("shows access-denied for 403", async () => {
    memberMock.mockImplementation(() => Promise.reject(new ApiError(403, "forbidden")));
    render(<MemberPortal />);
    await waitFor(() => expect(screen.getByText(/does not have member-portal access/i)).toBeInTheDocument());
  });

  it("shows the no-membership hint for 404", async () => {
    memberMock.mockImplementation(() => Promise.reject(new ApiError(404, "no linked member record")));
    render(<MemberPortal />);
    await waitFor(() => expect(screen.getByText(/no gym membership is linked/i)).toBeInTheDocument());
  });

  it("shows a generic server message for 5xx", async () => {
    memberMock.mockImplementation(() => Promise.reject(new ApiError(500, "boom")));
    render(<MemberPortal />);
    await waitFor(() => expect(screen.getByText(/ran into a problem/i)).toBeInTheDocument());
  });

  it("renders member data on success", async () => {
    memberMock.mockResolvedValue({ name: "Asha", membership_type: "Monthly", status: "active" });
    render(<MemberPortal />);
    await waitFor(() => expect(screen.getByText("Asha")).toBeInTheDocument());
  });
});
