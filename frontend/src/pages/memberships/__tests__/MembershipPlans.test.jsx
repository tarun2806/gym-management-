import { describe, it, expect, vi, beforeEach } from "vitest";
import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";

const planList = vi.fn();
const planCreate = vi.fn();
const planUpdate = vi.fn();
const planRemove = vi.fn();
const planCatalog = vi.fn();
const templateList = vi.fn();
const templateImport = vi.fn();
const memberList = vi.fn();
const notify = vi.fn();

vi.mock("../../../contexts/AuthContext", () => ({
  useAuth: () => ({ user: { id: "u1", username: "owner" } })
}));
vi.mock("../../../contexts/OrganizationContext", () => ({
  useOrganization: () => ({ currentOrganization: { id: "org1", name: "Power Fitness" } })
}));
vi.mock("../../../components/ui/Toast", () => ({
  useToast: () => ({ notify })
}));
vi.mock("../../../lib/audit", () => ({ logAudit: vi.fn() }));
vi.mock("../../../lib/services", () => ({
  planService: {
    list: (...a) => planList(...a),
    catalog: (...a) => planCatalog(...a),
    create: (...a) => planCreate(...a),
    update: (...a) => planUpdate(...a),
    remove: (...a) => planRemove(...a)
  },
  planTemplateService: {
    list: (...a) => templateList(...a),
    importTemplate: (...a) => templateImport(...a)
  },
  memberService: { list: (...a) => memberList(...a) }
}));

import MembershipPlans from "../MembershipPlans";

const discountedPlan = {
  id: "p1",
  name: "Quarterly Membership",
  price: 3999,
  discount_price: 2999,
  currency: "INR",
  status: "active",
  duration_value: 3,
  duration_unit: "month",
  benefits: ["Gym floor access", "Group classes"],
  offer_title: "Festive Offer",
  offerActive: true,
  payablePrice: 2999,
  discountPercent: 25,
  savingsAmount: 1000
};

const plainPlan = {
  id: "p2",
  name: "Day Pass",
  price: 199,
  currency: "INR",
  status: "active",
  duration_value: 1,
  duration_unit: "day",
  benefits: ["Gym floor access"]
};

const renderPage = async () => {
  render(<MembershipPlans />);
  await screen.findByText("Membership Plans");
};

describe("MembershipPlans page", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    planList.mockResolvedValue([discountedPlan, plainPlan]);
    memberList.mockResolvedValue([]);
    templateList.mockResolvedValue([]);
    planCreate.mockResolvedValue("new-id");
    planUpdate.mockResolvedValue(undefined);
    planRemove.mockResolvedValue(undefined);
    templateImport.mockResolvedValue("imported-id");
    vi.stubGlobal("confirm", vi.fn(() => true));
  });

  it("renders plan cards with live discount pricing", async () => {
    await renderPage();
    expect(await screen.findByText("Quarterly Membership")).toBeInTheDocument();
    expect(screen.getByText("₹2,999")).toBeInTheDocument();
    expect(screen.getByText("₹3,999")).toBeInTheDocument();
    expect(screen.getByText(/25% OFF/)).toBeInTheDocument();
    expect(screen.getByText("Festive Offer")).toBeInTheDocument();
    expect(screen.getByText("Day Pass")).toBeInTheDocument();
    expect(screen.getByText("₹199")).toBeInTheDocument();
  });

  it("does not show strikethrough pricing for plans without an offer", async () => {
    await renderPage();
    await screen.findByText("Day Pass");
    const dayCard = screen.getByText("Day Pass").closest("div.rounded-3xl");
    expect(dayCard.querySelector(".line-through")).toBeNull();
    expect(dayCard.textContent).not.toMatch(/OFF/);
  });

  it("opens the custom plan editor and submits a validated payload", async () => {
    await renderPage();
    await userEvent.click(screen.getByRole("button", { name: /new plan/i }));
    expect(await screen.findByText("Create Custom Plan")).toBeInTheDocument();

    await userEvent.type(screen.getByPlaceholderText(/e.g. Monthly Membership/i), "Trial Week");
    const priceInputs = screen.getAllByPlaceholderText("1499");
    await userEvent.type(priceInputs[0], "999");
    await userEvent.click(screen.getByRole("button", { name: /create plan/i }));

    await waitFor(() => expect(planCreate).toHaveBeenCalled());
    const [scope, body] = planCreate.mock.calls[0];
    expect(scope).toEqual({ orgId: "org1" });
    expect(body.name).toBe("Trial Week");
    expect(body.price).toBe(999);
    expect(body.duration_unit).toBe("month");
    expect(body.status).toBe("active");
  });

  it("blocks submit when discount is not below original price", async () => {
    await renderPage();
    await userEvent.click(screen.getByRole("button", { name: /new plan/i }));
    await screen.findByText("Create Custom Plan");
    await userEvent.type(screen.getByPlaceholderText(/e.g. Monthly Membership/i), "Bad Plan");
    const inputs = screen.getAllByPlaceholderText(/^(1499|Optional)$/);
    await userEvent.type(inputs[0], "1000");
    await userEvent.type(inputs[1], "1000");
    await userEvent.click(screen.getByRole("button", { name: /create plan/i }));
    expect(planCreate).not.toHaveBeenCalled();
    expect(await screen.findByText(/lower than the original/i)).toBeInTheDocument();
  });

  it("opens the template library and imports a template as draft", async () => {
    templateList.mockResolvedValue([{
      id: "t1", code: "monthly", name: "Monthly Membership",
      reference_price: 1499, currency: "INR",
      duration_value: 1, duration_unit: "month",
      benefits: ["Gym floor access"], version: 1
    }]);
    await renderPage();
    await userEvent.click(screen.getByRole("button", { name: /template library/i }));
    // "Template Library" appears on both the header button and the modal title
    expect((await screen.findAllByText("Template Library")).length).toBeGreaterThan(1);
    expect(await screen.findByText("Monthly Membership")).toBeInTheDocument();

    await userEvent.click(screen.getByRole("button", { name: /^import$/i }));
    await waitFor(() => expect(templateImport).toHaveBeenCalledWith({ orgId: "org1" }, "t1"));
    await waitFor(() => expect(planList).toHaveBeenCalledTimes(2)); // refetch after import
  });

  it("marks already-imported templates and disables re-import", async () => {
    planList.mockResolvedValue([{ ...plainPlan, source_template_id: "t9" }]);
    templateList.mockResolvedValue([{
      id: "t9", code: "x", name: "Imported One",
      reference_price: 100, currency: "INR",
      duration_value: 1, duration_unit: "month", benefits: [], version: 1
    }]);
    await renderPage();
    await userEvent.click(screen.getByRole("button", { name: /template library/i }));
    const btn = await screen.findByRole("button", { name: /imported/i });
    expect(btn).toBeDisabled();
    expect(templateImport).not.toHaveBeenCalled();
  });

  it("toggles plan status through the API", async () => {
    await renderPage();
    await screen.findByText("Day Pass");
    const dayCard = screen.getByText("Day Pass").closest("div.rounded-3xl");
    await userEvent.click(dayCard.querySelector('button[title="Deactivate plan"]'));
    await waitFor(() => expect(planUpdate).toHaveBeenCalledWith({ orgId: "org1" }, "p2", { status: "inactive" }));
  });
});
