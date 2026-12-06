import { describe, it, expect, vi, beforeEach } from "vitest";
import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter } from "react-router-dom";
import Contact from "../Contact";
import MarketingLayout from "../MarketingLayout";
import Pricing from "../Pricing";
import { api, ApiError } from "../../../lib/api";

vi.mock("../../../lib/api", () => ({
  api: vi.fn(),
  ApiError: class ApiError extends Error {
    constructor(status, message) {
      super(message);
      this.status = status;
    }
  },
}));

const renderContact = () =>
  render(
    <MemoryRouter>
      <Contact />
    </MemoryRouter>
  );

const fillValid = async (user) => {
  await user.type(screen.getByLabelText(/Full name/), "Jane Owner");
  await user.type(screen.getByLabelText(/Gym \/ organization name/), "Flex Gym");
  await user.type(screen.getByLabelText(/Business email/), "jane@flexgym.com");
  await user.type(screen.getByLabelText(/Mobile number/), "+91 98765 43210");
  await user.type(screen.getByLabelText(/City/), "Mumbai");
};

beforeEach(() => {
  vi.clearAllMocks();
});

describe("Contact page", () => {
  it("renders heading, description and all form fields", () => {
    renderContact();
    expect(
      screen.getByRole("heading", { name: /let's build a stronger gym business/i })
    ).toBeInTheDocument();
    expect(screen.getByLabelText(/Full name/)).toBeInTheDocument();
    expect(screen.getByLabelText(/Gym \/ organization name/)).toBeInTheDocument();
    expect(screen.getByLabelText(/Business email/)).toBeInTheDocument();
    expect(screen.getByLabelText(/Mobile number/)).toBeInTheDocument();
    expect(screen.getByLabelText(/City/)).toBeInTheDocument();
    expect(screen.getByLabelText(/Number of branches/)).toBeInTheDocument();
    expect(screen.getByLabelText(/Message/)).toBeInTheDocument();
  });

  it("rejects empty submission with required-field errors and no API call", async () => {
    const user = userEvent.setup();
    renderContact();
    await user.click(screen.getByRole("button", { name: /send enquiry/i }));
    expect(await screen.findByText("Full name is required")).toBeInTheDocument();
    expect(screen.getByText("Gym / organization name is required")).toBeInTheDocument();
    expect(screen.getByText("Business email is required")).toBeInTheDocument();
    expect(screen.getByText("Mobile number is required")).toBeInTheDocument();
    expect(screen.getByText("City is required")).toBeInTheDocument();
    expect(api).not.toHaveBeenCalled();
  });

  it("rejects invalid email and phone", async () => {
    const user = userEvent.setup();
    renderContact();
    await fillValid(user);
    const email = screen.getByLabelText(/Business email/);
    await user.clear(email);
    await user.type(email, "not-an-email");
    const phone = screen.getByLabelText(/Mobile number/);
    await user.clear(phone);
    await user.type(phone, "123");
    await user.click(screen.getByRole("button", { name: /send enquiry/i }));
    expect(await screen.findByText("Enter a valid email address")).toBeInTheDocument();
    expect(screen.getByText("Enter a valid mobile number")).toBeInTheDocument();
    expect(api).not.toHaveBeenCalled();
  });

  it("submits kind=ENQUIRY payload and shows success message", async () => {
    api.mockResolvedValue({ received: true, duplicate: false });
    const user = userEvent.setup();
    renderContact();
    await fillValid(user);
    await user.type(screen.getByLabelText(/Message/), "Interested in multi-branch");
    await user.click(screen.getByRole("button", { name: /send enquiry/i }));

    await waitFor(() => expect(api).toHaveBeenCalledTimes(1));
    expect(api).toHaveBeenCalledWith("/api/onboarding-requests", {
      method: "POST",
      body: expect.objectContaining({
        full_name: "Jane Owner",
        organization_name: "Flex Gym",
        email: "jane@flexgym.com",
        phone: "+91 98765 43210",
        city: "Mumbai",
        branch_count: 1,
        request_type: "DEMO",
        message: "Interested in multi-branch",
        kind: "ENQUIRY",
      }),
    });
    expect(
      await screen.findByText(/thank you for contacting gympro/i)
    ).toBeInTheDocument();
    expect(screen.getByText(/does not create an account or activate a subscription/i)).toBeInTheDocument();
  });

  it("sends the selected request type (owner account / existing gym)", async () => {
    api.mockResolvedValue({ received: true, duplicate: false });
    const user = userEvent.setup();
    renderContact();
    await user.click(screen.getByLabelText(/Gym owner account/));
    await fillValid(user);
    await user.click(screen.getByRole("button", { name: /send enquiry/i }));
    await waitFor(() => expect(api).toHaveBeenCalledTimes(1));
    expect(api).toHaveBeenCalledWith(
      "/api/onboarding-requests",
      expect.objectContaining({
        body: expect.objectContaining({ request_type: "OWNER_ACCOUNT", kind: "ENQUIRY" }),
      })
    );
  });

  it("treats duplicate response identically to success (privacy-safe)", async () => {
    api.mockResolvedValue({ received: true, duplicate: true });
    const user = userEvent.setup();
    renderContact();
    await fillValid(user);
    await user.click(screen.getByRole("button", { name: /send enquiry/i }));
    expect(await screen.findByText(/thank you for contacting gympro/i)).toBeInTheDocument();
    expect(screen.queryByText(/already/i)).not.toBeInTheDocument();
  });

  it("shows rate-limit message on 429", async () => {
    api.mockRejectedValue(new ApiError(429, "rate limited"));
    const user = userEvent.setup();
    renderContact();
    await fillValid(user);
    await user.click(screen.getByRole("button", { name: /send enquiry/i }));
    expect(await screen.findByText(/too many requests/i)).toBeInTheDocument();
  });

  it("shows generic error on server failure", async () => {
    api.mockRejectedValue(new ApiError(500, "boom"));
    const user = userEvent.setup();
    renderContact();
    await fillValid(user);
    await user.click(screen.getByRole("button", { name: /send enquiry/i }));
    expect(await screen.findByText(/something went wrong/i)).toBeInTheDocument();
  });

  it("shows loading state while submitting", async () => {
    let resolve;
    api.mockReturnValue(new Promise((r) => (resolve = r)));
    const user = userEvent.setup();
    renderContact();
    await fillValid(user);
    const btn = screen.getByRole("button", { name: /send enquiry/i });
    await user.click(btn);
    await waitFor(() => expect(screen.getByRole("button", { name: /sending/i })).toBeDisabled());
    resolve({ received: true });
    await screen.findByText(/thank you for contacting gympro/i);
  });
});

describe("Marketing navigation", () => {
  it("desktop and mobile nav plus footer link to /contact", async () => {
    const user = userEvent.setup();
    render(
      <MemoryRouter>
        <MarketingLayout>
          <div />
        </MarketingLayout>
      </MemoryRouter>
    );
    // Desktop nav
    const desktopLinks = screen.getAllByRole("link", { name: "Contact" });
    expect(desktopLinks.length).toBeGreaterThanOrEqual(2); // nav + footer
    expect(desktopLinks[0]).toHaveAttribute("href", "/contact");
    // Mobile nav
    await user.click(screen.getByRole("button", { name: /toggle menu/i }));
    const mobileLinks = screen.getAllByRole("link", { name: "Contact" });
    expect(mobileLinks.some((l) => l.getAttribute("href") === "/contact")).toBe(true);
  });
});

describe("Pricing CTA", () => {
  it("plan cards link to /contact as Request Gym Activation", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn().mockResolvedValue({
        ok: true,
        json: async () => [
          {
            id: "p1",
            name: "Starter",
            monthly_price: "999.00",
            annual_price: "9990.00",
            currency: "INR",
            duration_days: 365,
          },
        ],
      })
    );
    render(
      <MemoryRouter>
        <Pricing />
      </MemoryRouter>
    );
    const cta = await screen.findByRole("link", { name: /request gym activation/i });
    expect(cta).toHaveAttribute("href", "/contact");
    vi.unstubAllGlobals();
  });
});
