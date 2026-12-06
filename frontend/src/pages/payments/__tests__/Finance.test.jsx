import { describe, it, expect, vi, beforeEach } from "vitest";
import { render, screen, waitFor } from "@testing-library/react";

const summaryMock = vi.fn();
const plMock = vi.fn();
vi.mock("../../../lib/services", () => ({
  financeService: {
    summary: (...a) => summaryMock(...a),
    pl: (...a) => plMock(...a),
    employees: vi.fn().mockResolvedValue([])
  }
}));
vi.mock("../../../lib/currency", () => ({
  useCurrency: () => ({ symbol: "₹", code: "INR", format: (n) => `₹${Number(n).toLocaleString("en-IN")}` })
}));
vi.mock("../../../contexts/OrganizationContext", () => ({
  useOrganization: () => ({
    currentOrganization: { id: "org1", name: "Gym" },
    currentBranch: null,
    branches: [{ id: "b1", name: "Andheri" }]
  })
}));

import Finance from "../Finance";

const summary = {
  from: "2025-01-01", to: "2025-01-31", currency: "INR",
  revenue: 50000, refunds: 1000, net_revenue: 49000,
  operating_expenses: 12000, staff_costs: 30000, net_profit: 7000,
  pending_payments_count: 2, pending_payments_amount: 4000,
  outstanding_invoices: 8000, unpaid_payroll: 15000,
  expense_by_category: { Rent: 10000, Utilities: 2000 },
  revenue_by_source: { membership: 40000, invoice: 10000 },
  branch_breakdown: [{ branch_id: null, branch_name: "Head Office", revenue: 50000, expenses: 42000, net: 8000 }],
  monthly_trend: [{ month: "2025-01", revenue: 50000, expenses: 42000, net: 8000 }]
};

const pl = {
  basis: "cash", revenue: { membership: 40000, invoices: 10000, other: 0, gross: 50000 },
  refunds_and_reversals: 1000, net_revenue: 49000,
  operating_expenses: { Rent: 10000 }, total_operating_expenses: 12000,
  staff_costs: 30000, net_profit: 7000, profit_margin_pct: 14
};

describe("Finance dashboard", () => {
  beforeEach(() => {
    summaryMock.mockReset(); plMock.mockReset();
    summaryMock.mockResolvedValue(summary);
    plMock.mockResolvedValue(pl);
  });

  it("renders KPI cards and breakdowns from backend summary", async () => {
    render(<Finance />);
    await waitFor(() => expect(screen.getByText("Net Profit")).toBeInTheDocument());
    expect(screen.getByText("Outstanding Invoices")).toBeInTheDocument();
    expect(screen.getByText("Unpaid Payroll")).toBeInTheDocument();
    expect(screen.getAllByText("Rent").length).toBeGreaterThan(0);
    expect(screen.getByText("Profit & Loss")).toBeInTheDocument();
    expect(summaryMock).toHaveBeenCalledWith({ orgId: "org1" },
      expect.objectContaining({ from: expect.any(String), to: expect.any(String) }));
    expect(plMock).toHaveBeenCalled();
  });

  it("shows error state with retry when the API fails", async () => {
    summaryMock.mockRejectedValue(new Error("boom"));
    plMock.mockRejectedValue(new Error("boom"));
    render(<Finance />);
    await waitFor(() => expect(screen.getByText(/boom/i)).toBeInTheDocument());
  });
});
