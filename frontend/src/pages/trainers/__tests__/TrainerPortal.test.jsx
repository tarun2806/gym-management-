import { describe, it, expect, vi, beforeEach } from "vitest";
import { render, screen } from "@testing-library/react";

const profileMock = vi.fn();
const claimMock = vi.fn();
const clientsMock = vi.fn();
const plansMock = vi.fn();
const sessionsMock = vi.fn();
const classesMock = vi.fn();

vi.mock("../../../contexts/OrganizationContext", () => ({
  useOrganization: () => ({
    currentOrganization: { id: "org1", name: "Power Gym" },
    currentBranch: null,
    isLoading: false
  })
}));

vi.mock("../../../lib/services", () => ({
  trainerPortalService: {
    profile: (...a) => profileMock(...a),
    claim: (...a) => claimMock(...a),
    clients: (...a) => clientsMock(...a),
    plans: (...a) => plansMock(...a),
    sessions: (...a) => sessionsMock(...a),
    classes: (...a) => classesMock(...a)
  }
}));

vi.mock("../../../lib/api", () => ({
  ApiError: class ApiError extends Error {
    constructor(status, message) { super(message); this.status = status; }
  }
}));

import TrainerPortal from "../TrainerPortal";
import { ApiError } from "../../../lib/api";

const profile = {
  id: "tr1", organization_id: "org1", branch_id: "br1", name: "Coach One",
  email: "coach@x.com", phone: "999", specialization: "Strength", experience: "5y",
  status: "Active", org_role: "trainer", organization_name: "Power Gym", branch_name: "Main"
};

beforeEach(() => {
  vi.clearAllMocks();
  profileMock.mockResolvedValue(profile);
  claimMock.mockRejectedValue(new ApiError(404, "no unlinked trainer profile"));
  clientsMock.mockResolvedValue([
    { id: "m1", name: "Client One", status: "Active", plan_name: "Premium" }
  ]);
  plansMock.mockResolvedValue({
    workout_plans: [{ id: "w1", member_id: "m1", name: "Strength Block", level: "Intermediate", weeks: 8 }],
    diet_plans: [{ id: "d1", member_id: "m1", date: "2026-01-01", calories: 2000, goals: "Cut" }]
  });
  sessionsMock.mockResolvedValue([
    { id: "s1", member_id: "m1", scheduled_date: "2026-01-10", scheduled_time: "10:00", status: "scheduled" }
  ]);
  classesMock.mockResolvedValue([
    { id: "c1", name: "HIIT", schedule_time: "18:00", capacity: 10, enrolled: 4, status: "Active" }
  ]);
});

describe("TrainerPortal", () => {
  it("loads trainer profile and assigned org-scoped data", async () => {
    render(<TrainerPortal />);
    expect(await screen.findByText("Welcome, Coach One")).toBeInTheDocument();
    expect((await screen.findAllByText("Client One")).length).toBeGreaterThan(0);
    expect(screen.getByText("Strength Block")).toBeInTheDocument();
    expect(screen.getByText("HIIT")).toBeInTheDocument();
    expect(profileMock).toHaveBeenCalledWith({ orgId: "org1" });
    expect(clientsMock).toHaveBeenCalledWith({ orgId: "org1" });
  });

  it("shows a clear state when no trainer profile is linked", async () => {
    profileMock.mockRejectedValue(new ApiError(404, "no linked trainer profile"));
    render(<TrainerPortal />);
    expect(await screen.findByText("Trainer profile unavailable")).toBeInTheDocument();
    expect(screen.getByText(/no trainer profile is linked/i)).toBeInTheDocument();
    // one self-heal claim attempt was made before surfacing the error
    expect(claimMock).toHaveBeenCalledWith({ orgId: "org1" });
  });

  it("auto-claims an unlinked trainer profile then loads the portal", async () => {
    profileMock
      .mockRejectedValueOnce(new ApiError(404, "no linked trainer profile"))
      .mockResolvedValueOnce(profile);
    claimMock.mockResolvedValue({ id: "tr1", linked: true });
    render(<TrainerPortal />);
    expect(await screen.findByText("Welcome, Coach One")).toBeInTheDocument();
    expect(claimMock).toHaveBeenCalledWith({ orgId: "org1" });
  });

  it("shows forbidden state for members without back-office access", async () => {
    profileMock.mockRejectedValue(new ApiError(403, "Insufficient permissions"));
    render(<TrainerPortal />);
    expect(await screen.findByText(/does not have trainer-portal access/i)).toBeInTheDocument();
  });

  it("does not render owner financial data", async () => {
    render(<TrainerPortal />);
    await screen.findByText("Welcome, Coach One");
    expect(screen.queryByText(/revenue|payment|payroll|expense/i)).not.toBeInTheDocument();
  });
});
