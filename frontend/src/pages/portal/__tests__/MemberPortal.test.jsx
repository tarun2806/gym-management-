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
    membership: vi.fn().mockRejectedValue(new Error("skip")),
    purchase: vi.fn().mockRejectedValue(new Error("skip")),
    bookClass: vi.fn(),
    cancelBooking: vi.fn()
  },
  planService: {
    catalog: vi.fn().mockRejectedValue(new Error("skip"))
  }
}));

import MemberPortal from "../MemberPortal";
import { ApiError } from "../../../lib/api";
import { planService } from "../../../lib/services";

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

  it("shows discounted plan pricing from the catalog", async () => {
    memberMock.mockResolvedValue({ name: "Asha", membership_type: "Monthly", status: "active" });
    planService.catalog.mockResolvedValueOnce([{
      id: "p1",
      name: "Monthly Membership",
      price: 1499,
      discount_price: 999,
      currency: "INR",
      offerActive: true,
      payablePrice: 999,
      discountPercent: 33.36,
      savingsAmount: 500,
      offer_title: "Festive Offer",
      duration_value: 1,
      duration_unit: "month",
      benefits: ["Gym floor access"]
    }]);
    render(<MemberPortal />);
    await waitFor(() => expect(screen.getByText("Monthly Membership")).toBeInTheDocument());
    expect(screen.getByText("₹999")).toBeInTheDocument();
    expect(screen.getByText(/33\.36% OFF/)).toBeInTheDocument();
    expect(screen.getByText("Festive Offer")).toBeInTheDocument();
  });

  it("shows only the original price when no offer is active", async () => {
    memberMock.mockResolvedValue({ name: "Asha", membership_type: "Monthly", status: "active" });
    planService.catalog.mockResolvedValueOnce([{
      id: "p2",
      name: "Plain Plan",
      price: 1499,
      discount_price: null,
      currency: "INR",
      offerActive: false,
      payablePrice: 1499,
      duration_value: 1,
      duration_unit: "month"
    }]);
    render(<MemberPortal />);
    await waitFor(() => expect(screen.getByText("Plain Plan")).toBeInTheDocument());
    expect(screen.getByText("₹1,499")).toBeInTheDocument();
    expect(screen.queryByText(/OFF/)).not.toBeInTheDocument();
    expect(screen.queryByText(/line-through/)).not.toBeInTheDocument();
  });

  it("shows the suspension banner and keeps billing sections for suspended members", async () => {
    memberMock.mockResolvedValue({ name: "Asha", membership_type: "Monthly", status: "Suspended" });
    const { memberPortalService } = await import("../../../lib/services");
    memberPortalService.membership.mockResolvedValueOnce({
      account_status: "SUSPENDED",
      suspension_reason: "dues pending",
      expiry_date: "2026-01-01",
      membership_valid: true
    });
    planService.catalog.mockResolvedValueOnce([{
      id: "p3", name: "Renewal Plan", price: 999, currency: "INR",
      offerActive: false, payablePrice: 999, duration_value: 1, duration_unit: "month"
    }]);
    render(<MemberPortal />);
    await waitFor(() => expect(screen.getByText(/account suspended/i)).toBeInTheDocument());
    expect(screen.getByText(/dues pending/)).toBeInTheDocument();
    // Billing/plans stay reachable; gym features are hidden.
    expect(screen.getByText("Membership Plans")).toBeInTheDocument();
    expect(screen.queryByText("Book a Class")).not.toBeInTheDocument();
    expect(screen.queryByText("Workout Plan")).not.toBeInTheDocument();
  });

  it("lets a suspended member pick a payment method and records the purchase", async () => {
    const { memberPortalService } = await import("../../../lib/services");
    memberMock.mockResolvedValue({ name: "Asha", membership_type: "", status: "Suspended" });
    memberPortalService.membership.mockResolvedValue({
      account_status: "SUSPENDED", suspension_reason: "", expiry_date: "", membership_valid: false
    });
    memberPortalService.payments.mockResolvedValue({ items: [], total: 0 });
    memberPortalService.purchase.mockResolvedValue({ payment_id: "pay1", status: "pending", amount: 1499 });
    planService.catalog.mockResolvedValue([{
      id: "p9", name: "Monthly Membership", price: 1499, currency: "INR",
      offerActive: false, payablePrice: 1499, duration_value: 1, duration_unit: "month"
    }]);
    render(<MemberPortal />);
    await waitFor(() => expect(screen.getByText("Monthly Membership")).toBeInTheDocument());

    // Payment method selector defaults to UPI and is changeable.
    const select = screen.getByLabelText(/pay via/i);
    expect(select.value).toBe("upi");
    const { fireEvent } = await import("@testing-library/react");
    fireEvent.change(select, { target: { value: "cash" } });
    fireEvent.click(screen.getByRole("button", { name: /pay at front desk/i }));

    await waitFor(() => expect(memberPortalService.purchase).toHaveBeenCalledWith(
      expect.objectContaining({ plan_id: "p9", payment_method: "cash" })
    ));
    // A failed attempt keeps its idempotency key so the retry collapses
    // server-side into the same pending payment.
    memberPortalService.purchase.mockRejectedValueOnce(new Error("network"));
    fireEvent.click(screen.getByRole("button", { name: /pay at front desk/i }));
    await waitFor(() => expect(memberPortalService.purchase).toHaveBeenCalledTimes(2));
    const failedKey = memberPortalService.purchase.mock.calls[1][0].idempotency_key;
    expect(failedKey).toBeTruthy();
    memberPortalService.purchase.mockResolvedValueOnce({ payment_id: "pay2", status: "pending", amount: 1499 });
    fireEvent.click(screen.getByRole("button", { name: /pay at front desk/i }));
    await waitFor(() => expect(memberPortalService.purchase).toHaveBeenCalledTimes(3));
    expect(memberPortalService.purchase.mock.calls[2][0].idempotency_key).toBe(failedKey);
    await waitFor(() => expect(screen.getByText(/payment request recorded/i)).toBeInTheDocument());
  });
});
