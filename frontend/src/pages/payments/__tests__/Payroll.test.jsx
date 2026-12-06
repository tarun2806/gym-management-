import { describe, it, expect, vi, beforeEach } from "vitest";
import { render, screen, waitFor, fireEvent } from "@testing-library/react";

const apiMock = vi.fn();
vi.mock("../../../lib/api", () => ({
  api: (...a) => apiMock(...a),
  ApiError: class ApiError extends Error {
    constructor(status, message) { super(message); this.status = status; }
  }
}));

const employeesMock = vi.fn();
vi.mock("../../../lib/services", () => ({
  financeService: { employees: (...a) => employeesMock(...a) }
}));
vi.mock("../../../lib/currency", () => ({
  useCurrency: () => ({ symbol: "₹", code: "INR", format: (n) => `₹${Number(n).toLocaleString("en-IN")}` })
}));
vi.mock("../../../contexts/OrganizationContext", () => ({
  useOrganization: () => ({ currentOrganization: { id: "org1", name: "Gym" }, currentBranch: null })
}));
vi.mock("../../../components/ui/Toast", () => ({
  useToast: () => ({ notify: vi.fn() })
}));

import Payroll from "../Payroll";

const entry = {
  id: "p1", employee_id: "u1", employee_name: "Asha", employee_type: "staff",
  period_start: "2025-01-01", period_end: "2025-01-31",
  base_salary: 20000, allowances: 2000, bonuses: 1000, overtime: 500,
  deductions: 1500, advance_adjustments: 1000, commission: 0,
  net_pay: 21000, status: "draft"
};

const emp = {
  employee_id: "u1", employee_name: "Asha", employee_type: "staff",
  role: "staff", branch_name: "Head Office", email: "asha@gym.com", status: "active"
};

describe("Payroll page", () => {
  beforeEach(() => {
    apiMock.mockReset();
    employeesMock.mockReset();
    employeesMock.mockResolvedValue([emp]);
    apiMock.mockImplementation((url, opts) => {
      if (url === "/api/payroll" && !opts?.method) return Promise.resolve([entry]);
      if (url === "/api/payroll" && opts?.method === "POST") return Promise.resolve({ id: "p2" });
      return Promise.resolve({});
    });
  });

  it("lists payroll entries with computed net pay", async () => {
    render(<Payroll />);
    await waitFor(() => expect(screen.getByText("Asha")).toBeInTheDocument());
    expect(screen.getByText("draft")).toBeInTheDocument();
    expect(screen.getAllByText(/21,000/).length).toBeGreaterThan(0);
  });

  it("selects an employee via search and submits server-computed fields only", async () => {
    render(<Payroll />);
    await waitFor(() => expect(screen.getByText("Asha")).toBeInTheDocument());
    fireEvent.click(screen.getByRole("button", { name: /new payroll entry/i }));

    const search = await screen.findByPlaceholderText(/search by name or email/i);
    fireEvent.change(search, { target: { value: "asha" } });
    await waitFor(() => expect(employeesMock).toHaveBeenCalled());
    const option = await screen.findByText(/asha@gym\.com/);
    fireEvent.click(option.closest("button"));

    fireEvent.change(screen.getByPlaceholderText(/basic salary/i), { target: { value: "20000" } });
    fireEvent.click(screen.getByRole("button", { name: /create draft/i }));

    await waitFor(() => expect(apiMock).toHaveBeenCalledWith(
      "/api/payroll", expect.objectContaining({ method: "POST" })
    ));
    const body = apiMock.mock.calls.find((c) => c[0] === "/api/payroll" && c[1]?.method === "POST")[1].body;
    expect(body.employee_id).toBe("u1");
    expect(body.employee_type).toBe("staff");
    expect(body).not.toHaveProperty("employee_name"); // resolved server-side
    expect(body).not.toHaveProperty("net_pay");       // computed server-side
  });
});
