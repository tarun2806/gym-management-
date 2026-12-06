import { describe, it, expect, vi, beforeEach } from "vitest";
import { render, screen, waitFor, fireEvent } from "@testing-library/react";

const apiMock = vi.fn();
vi.mock("../../../lib/api", () => ({
  api: (...a) => apiMock(...a),
  ApiError: class ApiError extends Error {
    constructor(status, message) { super(message); this.status = status; }
  }
}));

const lookupMock = vi.fn();
vi.mock("../../../lib/services", () => ({
  memberService: { lookup: (...a) => lookupMock(...a) }
}));

vi.mock("../../../contexts/OrganizationContext", () => ({
  useOrganization: () => ({ currentOrganization: { id: "org1", name: "Gym" }, currentBranch: null })
}));
vi.mock("../../../components/ui/Toast", () => ({
  useToast: () => ({ notify: vi.fn() })
}));

import Billing from "../Billing";

const invoiceRow = {
  id: "inv1", invoice_number: "INV-202612-0001", member_id: "m1",
  member_name: "Asha", member_phone: "999", member_plan: "VIP",
  total: 1000, amount_paid: 400, outstanding: 600,
  status: "partially_paid", due_date: "2026-12-31", issued_date: "2026-12-01"
};

const memberResult = {
  id: "m1", name: "Asha", phone: "999", email: "a@g.com",
  plan_name: "VIP", account_status: "ACTIVE"
};

describe("Billing page", () => {
  beforeEach(() => {
    apiMock.mockReset();
    lookupMock.mockReset();
    apiMock.mockImplementation((url, opts) => {
      if (url === "/api/invoices" && (!opts || !opts.method)) return Promise.resolve([invoiceRow]);
      if (url === "/api/invoices" && opts?.method === "POST") return Promise.resolve({ id: "inv2" });
      return Promise.resolve({});
    });
  });

  it("lists invoices with member name and outstanding balance", async () => {
    render(<Billing />);
    await waitFor(() => expect(screen.getByText("INV-202612-0001")).toBeInTheDocument());
    expect(screen.getByText("Asha")).toBeInTheDocument();
    expect(screen.getAllByText("Partially paid").length).toBeGreaterThan(0);
  });

  it("searches members by name and submits member_id with server-side items", async () => {
    lookupMock.mockResolvedValue([memberResult]);
    render(<Billing />);
    await waitFor(() => expect(screen.getByText("INV-202612-0001")).toBeInTheDocument());

    fireEvent.click(screen.getByRole("button", { name: /new invoice/i }));
    const search = screen.getByPlaceholderText(/search by name, phone or email/i);
    fireEvent.change(search, { target: { value: "asha" } });
    await waitFor(() => expect(lookupMock).toHaveBeenCalled());
    // The dropdown row is uniquely identified by its detail line.
    const detailLine = await screen.findByText(/999 · a@g\.com · VIP/);
    fireEvent.click(detailLine.closest("button"));

    // Fill the single line item and submit.
    fireEvent.change(screen.getByPlaceholderText("Description"), { target: { value: "PT session" } });
    const numbers = screen.getAllByPlaceholderText(/unit price/i);
    fireEvent.change(numbers[0], { target: { value: "500" } });
    fireEvent.change(screen.getByPlaceholderText("Qty"), { target: { value: "2" } });
    fireEvent.click(screen.getByRole("button", { name: /create invoice/i }));

    await waitFor(() => expect(apiMock).toHaveBeenCalledWith(
      "/api/invoices",
      expect.objectContaining({ method: "POST" })
    ));
    const body = apiMock.mock.calls.find((c) => c[0] === "/api/invoices" && c[1]?.method === "POST")[1].body;
    expect(body.member_id).toBe("m1"); // real id retained internally
    expect(body.items).toEqual([{ description: "PT session", quantity: 2, unit_price: 500 }]);
    expect(body).not.toHaveProperty("total"); // totals are server-computed
    expect(body).not.toHaveProperty("subtotal");
  });

  it("offers record-payment only for unpaid states and sends amount+method", async () => {
    render(<Billing />);
    await waitFor(() => expect(screen.getByText("INV-202612-0001")).toBeInTheDocument());
    fireEvent.click(screen.getByRole("button", { name: /^pay$/i }));

    await waitFor(() => expect(screen.getAllByText(/record payment/i).length).toBeGreaterThan(0));
    const amountInput = document.querySelector('input[type="number"]');
    fireEvent.change(amountInput, { target: { value: "600" } });
    fireEvent.click(screen.getAllByRole("button", { name: /record payment/i }).pop());

    await waitFor(() => expect(apiMock).toHaveBeenCalledWith(
      "/api/invoices/inv1/payments",
      expect.objectContaining({ method: "POST" })
    ));
    const body = apiMock.mock.calls.find((c) => c[0] === "/api/invoices/inv1/payments")[1].body;
    expect(body.amount).toBe(600);
    expect(body.payment_method).toBe("cash");
    expect(body.idempotency_key).toBeTruthy();
  });
});
