import { describe, it, expect, vi, beforeEach } from "vitest";
import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";

const apiMock = vi.fn();
const ORG = { id: "org1", name: "Power Fitness" };

vi.mock("../../../contexts/OrganizationContext", () => ({
  useOrganization: () => ({
    currentOrganization: ORG,
    currentBranch: null,
    isLoading: false,
    hasPermission: () => true
  })
}));

vi.mock("../../../components/ui/Toast", () => ({
  useToast: () => ({ notify: vi.fn() })
}));

vi.mock("../../../lib/api", () => ({
  api: (...a) => apiMock(...a),
  ApiError: class ApiError extends Error {}
}));

import PersonalTraining from "../PersonalTraining";

const pkg = { id: "p1", name: "Starter Pack", sessions: 10, price: 500, duration_days: 30, status: "active" };

beforeEach(() => {
  apiMock.mockReset();
});

describe("PersonalTraining — load states", () => {
  it("renders packages when both fetches succeed", async () => {
    apiMock.mockImplementation((path) =>
      Promise.resolve(path === "/api/pt-packages" ? [pkg] : []));
    render(<PersonalTraining />);
    expect(await screen.findByText("Starter Pack")).toBeInTheDocument();
    expect(screen.queryByRole("alert")).not.toBeInTheDocument();
  });

  it("shows an error state with retry instead of a blank content area when fetches fail", async () => {
    apiMock.mockRejectedValue(new Error("Cannot reach the GymPro server"));
    render(<PersonalTraining />);
    expect(await screen.findByRole("alert")).toBeInTheDocument();
    expect(screen.getByText(/Cannot reach the GymPro server/)).toBeInTheDocument();
    // No fake empty dataset is rendered.
    expect(screen.queryByText("Starter Pack")).not.toBeInTheDocument();
  });

  it("retry re-fetches and renders data after a transient failure", async () => {
    apiMock
      .mockRejectedValueOnce(new Error("boom"))
      .mockRejectedValueOnce(new Error("boom"))
      .mockImplementation((path) =>
        Promise.resolve(path === "/api/pt-packages" ? [pkg] : []));
    render(<PersonalTraining />);
    const retryBtn = await screen.findByRole("button", { name: /retry/i });
    await userEvent.click(retryBtn);
    expect(await screen.findByText("Starter Pack")).toBeInTheDocument();
    expect(screen.queryByRole("alert")).not.toBeInTheDocument();
    // Initial 2 calls + 2 retry calls.
    await waitFor(() => expect(apiMock).toHaveBeenCalledTimes(4));
  });
});
