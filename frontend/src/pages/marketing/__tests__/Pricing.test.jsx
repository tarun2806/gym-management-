import { describe, it, expect, vi, beforeEach, afterEach } from "vitest";
import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter } from "react-router-dom";
import Pricing from "../Pricing";

const PLANS = [
  {
    id: "p-starter",
    code: "starter",
    name: "Starter",
    description: "Independent gyms.",
    monthly_price: 999.0,
    annual_price: 9990.0,
    currency: "INR",
    duration_days: 365,
    features: JSON.stringify({
      max_branches: 1,
      max_active_members: 300,
      entitlements: ["member management", "attendance tracking"],
    }),
    status: "active",
  },
  {
    id: "p-pro",
    code: "professional",
    name: "Professional",
    description: "Growing gyms.",
    monthly_price: 1999.0,
    annual_price: 19990.0,
    currency: "INR",
    duration_days: 365,
    features: JSON.stringify({ entitlements: ["multi-branch management"] }),
    status: "active",
  },
  {
    id: "p-ent",
    code: "enterprise",
    name: "Enterprise",
    description: "Established gyms.",
    monthly_price: 3999.0,
    annual_price: 39990.0,
    currency: "INR",
    duration_days: 365,
    features: null,
    status: "active",
  },
];

const okResponse = (body) => ({ ok: true, json: async () => body });

const renderPricing = () =>
  render(
    <MemoryRouter>
      <Pricing />
    </MemoryRouter>
  );

const stubFetch = (impl) => {
  const fn = vi.fn(impl);
  vi.stubGlobal("fetch", fn);
  return fn;
};

beforeEach(() => {
  vi.clearAllMocks();
});

afterEach(() => {
  vi.unstubAllGlobals();
});

describe("Pricing page", () => {
  it("fetches plans from the public subscription endpoint", async () => {
    const fetchMock = stubFetch(async () => okResponse(PLANS));
    renderPricing();
    await screen.findByText("Starter");
    expect(fetchMock).toHaveBeenCalledWith(
      expect.stringContaining("/api/subscription/plans")
    );
  });

  it("renders all plans returned by the API — no hardcoded catalog", async () => {
    stubFetch(async () => okResponse(PLANS));
    renderPricing();
    expect(await screen.findByText("Starter")).toBeInTheDocument();
    expect(screen.getByText("Professional")).toBeInTheDocument();
    expect(screen.getByText("Enterprise")).toBeInTheDocument();
  });

  it("renders plan names/descriptions from the response, not constants", async () => {
    stubFetch(async () =>
      okResponse([{ ...PLANS[0], name: "Custom Plan", description: "From API" }])
    );
    renderPricing();
    expect(await screen.findByText("Custom Plan")).toBeInTheDocument();
    expect(screen.getByText("From API")).toBeInTheDocument();
    expect(screen.queryByText("Professional")).not.toBeInTheDocument();
  });

  it("shows annual prices by default with savings", async () => {
    stubFetch(async () => okResponse(PLANS));
    renderPricing();
    await screen.findByText("Starter");
    expect(screen.getByText("₹9,990")).toBeInTheDocument();
    expect(screen.getAllByText("/ year")).toHaveLength(3);
    expect(screen.getAllByText(/Save 17%/).length).toBeGreaterThan(0);
  });

  it("switches to monthly prices via the billing toggle", async () => {
    const user = userEvent.setup();
    stubFetch(async () => okResponse(PLANS));
    renderPricing();
    await screen.findByText("Starter");
    await user.click(screen.getByRole("button", { name: "Monthly" }));
    expect(screen.getByText("₹999")).toBeInTheDocument();
    expect(screen.getByText("₹1,999")).toBeInTheDocument();
    expect(screen.getByText("₹3,999")).toBeInTheDocument();
    expect(screen.getAllByText("/ month").length).toBe(3);
    await user.click(screen.getByRole("button", { name: "Annual" }));
    expect(screen.getByText("₹9,990")).toBeInTheDocument();
  });

  it("shows a loading state while plans are fetched", async () => {
    let resolve;
    stubFetch(() => new Promise((r) => (resolve = r)));
    renderPricing();
    expect(screen.getByText("Loading plans…")).toBeInTheDocument();
    resolve(okResponse(PLANS));
    expect(await screen.findByText("Starter")).toBeInTheDocument();
  });

  it("shows an empty state when the API returns no plans", async () => {
    stubFetch(async () => okResponse([]));
    renderPricing();
    expect(await screen.findByText(/no published plans yet/i)).toBeInTheDocument();
    expect(
      screen
        .getAllByRole("link", { name: /contact us/i })
        .some((l) => l.getAttribute("href") === "/contact")
    ).toBe(true);
  });

  it("shows an error state with retry on API failure", async () => {
    const fetchMock = vi
      .fn()
      .mockRejectedValueOnce(new Error("network down"))
      .mockResolvedValueOnce(okResponse(PLANS));
    vi.stubGlobal("fetch", fetchMock);
    const user = userEvent.setup();
    renderPricing();
    expect(
      await screen.findByText(/live plan pricing is temporarily unavailable/i)
    ).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: /try again/i }));
    expect(await screen.findByText("Starter")).toBeInTheDocument();
    expect(fetchMock).toHaveBeenCalledTimes(2);
  });

  it("shows error state on non-OK responses", async () => {
    stubFetch(async () => ({ ok: false, status: 500, json: async () => ({}) }));
    renderPricing();
    expect(
      await screen.findByText(/live plan pricing is temporarily unavailable/i)
    ).toBeInTheDocument();
  });

  it("renders parsed plan features as a list", async () => {
    stubFetch(async () => okResponse(PLANS));
    renderPricing();
    expect(await screen.findByText("member management")).toBeInTheDocument();
    expect(screen.getByText("multi-branch management")).toBeInTheDocument();
  });

  it("links every plan CTA to /contact", async () => {
    stubFetch(async () => okResponse(PLANS));
    renderPricing();
    await screen.findByText("Starter");
    const ctas = screen.getAllByRole("link", { name: /request gym activation/i });
    expect(ctas).toHaveLength(3);
    ctas.forEach((cta) => expect(cta).toHaveAttribute("href", "/contact"));
  });
});
