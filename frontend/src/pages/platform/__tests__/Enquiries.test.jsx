import { describe, it, expect, vi, beforeEach } from "vitest";
import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter, Routes, Route } from "react-router-dom";
import Enquiries from "../Enquiries";
import { buildMailto } from "../../../lib/enquiryMailto";
import PlatformLayout from "../PlatformLayout";
import { platformService } from "../../../lib/services";

vi.mock("../../../lib/services", () => ({
  platformService: {
    enquiryStats: vi.fn(),
    enquiries: vi.fn(),
    enquiry: vi.fn(),
    updateEnquiry: vi.fn(),
    markEnquiryContacted: vi.fn(),
    convertEnquiry: vi.fn(),
  },
}));

vi.mock("../../../contexts/AuthContext", () => ({
  useAuth: vi.fn(),
}));

import { useAuth } from "../../../contexts/AuthContext";

const stats = {
  total: 5, new: 2, reviewed: 1, contacted: 1, interested: 1,
  converted: 0, not_interested: 0, closed: 0,
};

const row = (over = {}) => ({
  id: "e1", full_name: "Jane Owner", organization_name: "Flex Gym",
  email: "jane@flexgym.com", phone: "+91 90000 00000", city: "Mumbai",
  branch_count: 2, status: "NEW",
  created_at: "2026-12-01T10:00:00Z", updated_at: "2026-12-01T10:00:00Z",
  ...over,
});

const page = (items, over = {}) => ({
  items, total: items.length, page: 0, size: 20, total_pages: 1, ...over,
});

const detail = (over = {}) => ({
  ...row(), message: "Need multi-branch support",
  internal_notes: null, events: [], contacted_at: null, converted_at: null,
  converted_request_id: null, ...over,
});

const renderPage = () =>
  render(
    <MemoryRouter>
      <Enquiries />
    </MemoryRouter>
  );

beforeEach(() => {
  vi.clearAllMocks();
  platformService.enquiryStats.mockResolvedValue(stats);
  platformService.enquiries.mockResolvedValue(page([row()]));
  platformService.enquiry.mockResolvedValue(detail());
  platformService.updateEnquiry.mockResolvedValue(detail());
  platformService.markEnquiryContacted.mockResolvedValue(detail({ status: "CONTACTED" }));
  platformService.convertEnquiry.mockResolvedValue(detail({ status: "CONVERTED", converted_request_id: "act-1" }));
});

describe("Enquiries dashboard", () => {
  it("renders stats from the backend endpoint", async () => {
    renderPage();
    expect(await screen.findByText("Total")).toBeInTheDocument();
    expect(platformService.enquiryStats).toHaveBeenCalled();
    expect(screen.getByText("5")).toBeInTheDocument(); // total
    expect(screen.getAllByText("Interested").length).toBeGreaterThan(0);
  });

  it("renders enquiry rows with all required fields", async () => {
    renderPage();
    expect(await screen.findByText("Jane Owner")).toBeInTheDocument();
    expect(screen.getByText("Flex Gym")).toBeInTheDocument();
    expect(screen.getByText("jane@flexgym.com")).toBeInTheDocument();
    expect(screen.getByText("+91 90000 00000")).toBeInTheDocument();
    expect(screen.getByText("Mumbai")).toBeInTheDocument();
    expect(screen.getAllByText("New").length).toBeGreaterThan(0);
  });

  it("passes search and status filters to the API", async () => {
    const user = userEvent.setup();
    renderPage();
    await screen.findByText("Jane Owner");
    await user.type(screen.getByLabelText("Search enquiries"), "flex");
    await user.click(screen.getByRole("button", { name: "Search" }));
    await waitFor(() =>
      expect(platformService.enquiries).toHaveBeenCalledWith(
        expect.objectContaining({ q: "flex", page: 0 })
      )
    );
    await user.selectOptions(screen.getByLabelText("Filter by status"), "INTERESTED");
    await waitFor(() =>
      expect(platformService.enquiries).toHaveBeenCalledWith(
        expect.objectContaining({ status: "INTERESTED" })
      )
    );
  });

  it("paginates via next button", async () => {
    platformService.enquiries
      .mockResolvedValueOnce(page([row()], { total: 40, total_pages: 2 }))
      .mockResolvedValue(page([row({ id: "e2", full_name: "Second" })], { page: 1, total_pages: 2 }));
    const user = userEvent.setup();
    renderPage();
    await user.click(await screen.findByRole("button", { name: "Next" }));
    await waitFor(() =>
      expect(platformService.enquiries).toHaveBeenCalledWith(expect.objectContaining({ page: 1 }))
    );
  });

  it("shows empty state when no enquiries", async () => {
    platformService.enquiries.mockResolvedValue(page([]));
    renderPage();
    expect(await screen.findByText(/no enquiries yet/i)).toBeInTheDocument();
  });

  it("shows error state and retries", async () => {
    platformService.enquiries.mockRejectedValueOnce(new Error("boom")).mockResolvedValue(page([row()]));
    const user = userEvent.setup();
    renderPage();
    expect(await screen.findByText("boom")).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Retry" }));
    expect(await screen.findByText("Jane Owner")).toBeInTheDocument();
  });
});

describe("Enquiry detail", () => {
  it("opens detail with applicant data, message and valid actions only", async () => {
    const user = userEvent.setup();
    renderPage();
    await user.click(await screen.findByText("Jane Owner"));
    const dialog = await screen.findByText("Need multi-branch support");
    expect(dialog).toBeInTheDocument();
    expect(platformService.enquiry).toHaveBeenCalledWith("e1");
    // NEW status: valid transitions + mark-contacted; NO convert, NO interested.
    expect(screen.getByRole("button", { name: "Mark Reviewed" })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Mark Contacted" })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Mark as contacted" })).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /convert to activation/i })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Mark Interested" })).not.toBeInTheDocument();
  });

  it("submits a status transition", async () => {
    const user = userEvent.setup();
    renderPage();
    await user.click(await screen.findByText("Jane Owner"));
    await user.click(await screen.findByRole("button", { name: "Mark Reviewed" }));
    await waitFor(() =>
      expect(platformService.updateEnquiry).toHaveBeenCalledWith("e1", { status: "REVIEWED" })
    );
  });

  it("adds an internal note", async () => {
    const user = userEvent.setup();
    renderPage();
    await user.click(await screen.findByText("Jane Owner"));
    await user.type(await screen.findByLabelText("Internal note"), "Spoke to owner");
    await user.click(screen.getByRole("button", { name: "Add note" }));
    await waitFor(() =>
      expect(platformService.updateEnquiry).toHaveBeenCalledWith("e1", { note: "Spoke to owner" })
    );
  });

  it("requires confirmation before conversion and calls convert endpoint", async () => {
    platformService.enquiry.mockResolvedValue(detail({ status: "INTERESTED" }));
    const user = userEvent.setup();
    renderPage();
    await user.click(await screen.findByText("Jane Owner"));
    await user.click(await screen.findByRole("button", { name: /convert to activation/i }));
    expect(platformService.convertEnquiry).not.toHaveBeenCalled();
    await user.click(screen.getByRole("button", { name: /confirm conversion/i }));
    await waitFor(() => expect(platformService.convertEnquiry).toHaveBeenCalledWith("e1"));
  });

  it("prevents duplicate submissions while busy", async () => {
    let resolveUpdate;
    platformService.updateEnquiry.mockReturnValue(new Promise((r) => (resolveUpdate = r)));
    const user = userEvent.setup();
    renderPage();
    await user.click(await screen.findByText("Jane Owner"));
    const btn = await screen.findByRole("button", { name: "Mark Reviewed" });
    await user.click(btn);
    await user.click(btn);
    expect(platformService.updateEnquiry).toHaveBeenCalledTimes(1);
    resolveUpdate(detail({ status: "REVIEWED" }));
  });
});

describe("Manual contact workflow", () => {
  it("buildMailto prefills recipient, subject and personalized body", () => {
    const href = buildMailto(detail());
    expect(href.startsWith("mailto:jane%40flexgym.com?")).toBe(true);
    expect(decodeURIComponent(href)).toContain("subject=Following up on your GymPro enquiry");
    expect(decodeURIComponent(href)).toContain("Hello Jane Owner,");
    expect(decodeURIComponent(href)).toContain("Flex Gym");
    expect(decodeURIComponent(href)).toContain("GymPro Team");
  });

  it("buildMailto handles missing optional fields gracefully", () => {
    const href = buildMailto({ email: "a@b.com", full_name: "", organization_name: "" });
    expect(decodeURIComponent(href)).toContain("Hello there,");
    expect(decodeURIComponent(href)).toContain("your gym");
  });

  it("shows Contact via Email link that does NOT call mark-contacted", async () => {
    const user = userEvent.setup();
    renderPage();
    await user.click(await screen.findByText("Jane Owner"));
    const mailto = await screen.findByRole("link", { name: /contact via email/i });
    expect(mailto).toHaveAttribute("href", expect.stringContaining("mailto:jane%40flexgym.com"));
    await user.click(mailto);
    expect(platformService.markEnquiryContacted).not.toHaveBeenCalled();
    expect(platformService.updateEnquiry).not.toHaveBeenCalled();
  });

  it("requires confirmation before recording contact", async () => {
    const user = userEvent.setup();
    renderPage();
    await user.click(await screen.findByText("Jane Owner"));
    await user.click(await screen.findByRole("button", { name: "Mark as contacted" }));
    expect(platformService.markEnquiryContacted).not.toHaveBeenCalled();
    expect(screen.getByText(/record that you have personally contacted/i)).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: /yes, mark as contacted/i }));
    await waitFor(() => expect(platformService.markEnquiryContacted).toHaveBeenCalledWith("e1"));
  });

  it("shows updated status and contact timestamp after marking contacted", async () => {
    const contacted = detail({ status: "CONTACTED", contacted_at: "2026-12-05T09:00:00Z" });
    platformService.markEnquiryContacted.mockResolvedValue(contacted);
    const user = userEvent.setup();
    renderPage();
    await user.click(await screen.findByText("Jane Owner"));
    await user.click(await screen.findByRole("button", { name: "Mark as contacted" }));
    await user.click(await screen.findByRole("button", { name: /yes, mark as contacted/i }));
    await waitFor(() => expect(screen.getAllByText("Contacted").length).toBeGreaterThan(0));
    expect(screen.getByText(/12\/5\/2026/)).toBeInTheDocument(); // contacted_at rendered
  });

  it("prevents duplicate mark-contacted submissions while busy", async () => {
    let resolveMark;
    platformService.markEnquiryContacted.mockReturnValue(new Promise((r) => (resolveMark = r)));
    const user = userEvent.setup();
    renderPage();
    await user.click(await screen.findByText("Jane Owner"));
    await user.click(await screen.findByRole("button", { name: "Mark as contacted" }));
    const confirm = screen.getByRole("button", { name: /yes, mark as contacted/i });
    await user.click(confirm);
    await user.click(confirm);
    expect(platformService.markEnquiryContacted).toHaveBeenCalledTimes(1);
    resolveMark(detail({ status: "CONTACTED" }));
  });

  it("shows backend error when mark-contacted fails", async () => {
    platformService.markEnquiryContacted.mockRejectedValue(new Error("cannot mark as contacted from status CLOSED"));
    const user = userEvent.setup();
    renderPage();
    await user.click(await screen.findByText("Jane Owner"));
    await user.click(await screen.findByRole("button", { name: "Mark as contacted" }));
    await user.click(await screen.findByRole("button", { name: /yes, mark as contacted/i }));
    expect(await screen.findByText(/cannot mark as contacted/i)).toBeInTheDocument();
  });

  it("hides contact actions for terminal statuses", async () => {
    platformService.enquiry.mockResolvedValue(detail({ status: "CONVERTED", converted_request_id: "act-9" }));
    const user = userEvent.setup();
    renderPage();
    await user.click(await screen.findByText("Jane Owner"));
    await screen.findByText(/converted to activation request/i);
    expect(screen.queryByRole("link", { name: /contact via email/i })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /mark as contacted/i })).not.toBeInTheDocument();
  });
});

describe("Platform admin access", () => {
  it("shows Contact Enquiries nav item for platform admins", () => {
    useAuth.mockReturnValue({ user: { platformAdmin: true }, isLoading: false, logout: vi.fn() });
    render(
      <MemoryRouter initialEntries={["/platform"]}>
        <Routes>
          <Route path="/platform" element={<PlatformLayout />}>
            <Route index element={<div>overview</div>} />
          </Route>
        </Routes>
      </MemoryRouter>
    );
    expect(screen.getByRole("link", { name: "Contact Enquiries" })).toHaveAttribute("href", "/platform/enquiries");
  });

  it("redirects non-admin users away from /platform", () => {
    useAuth.mockReturnValue({ user: { platformAdmin: false }, isLoading: false, logout: vi.fn() });
    render(
      <MemoryRouter initialEntries={["/platform/enquiries"]}>
        <Routes>
          <Route path="/platform" element={<PlatformLayout />}>
            <Route path="enquiries" element={<div>enquiries page</div>} />
          </Route>
          <Route path="/" element={<div>home</div>} />
        </Routes>
      </MemoryRouter>
    );
    expect(screen.queryByText("enquiries page")).not.toBeInTheDocument();
    expect(screen.getByText("home")).toBeInTheDocument();
  });
});
