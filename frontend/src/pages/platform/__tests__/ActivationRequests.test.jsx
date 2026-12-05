import { describe, it, expect, vi, beforeEach } from "vitest";
import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter, Routes, Route } from "react-router-dom";
import ActivationRequests from "../ActivationRequests";
import { buildActivationMailto, buildKeyDeliveryMailto } from "../../../lib/enquiryMailto";
import PlatformLayout from "../PlatformLayout";
import { platformService } from "../../../lib/services";

vi.mock("../../../lib/services", () => ({
  platformService: {
    activationRequestStats: vi.fn(),
    activationRequests: vi.fn(),
    activationRequest: vi.fn(),
    updateActivationRequest: vi.fn(),
    markActivationRequestContacted: vi.fn(),
    issueActivationKey: vi.fn(),
    markActivationKeySent: vi.fn(),
  },
}));

vi.mock("../../../contexts/AuthContext", () => ({
  useAuth: vi.fn(),
}));

import { useAuth } from "../../../contexts/AuthContext";

const stats = {
  total: 6, new: 2, contacted: 1, under_review: 1, approved: 1,
  rejected: 0, activation_key_issued: 1, completed: 0,
};

const row = (over = {}) => ({
  id: "a1", full_name: "Raj Owner", organization_name: "Iron Works Gym",
  email: "raj@ironworks.in", phone: "+91 90000 00001", city: "Delhi",
  branch_count: 1, status: "NEW",
  created_at: "2026-12-01T10:00:00Z", updated_at: "2026-12-01T10:00:00Z",
  ...over,
});

const page = (items, over = {}) => ({
  items, total: items.length, page: 0, size: 20, total_pages: 1, ...over,
});

const detail = (over = {}) => ({
  ...row(), message: "Want billing + attendance",
  internal_notes: null, events: [], contacted_at: null,
  activation_key_id: null, key_sent_at: null, key_sent_by: null,
  key: null, converted_request_id: null, ...over,
});

const issuedResponse = {
  request_id: "a1", activation_key_id: "key-9",
  key: "gympro_own_SECRETRAWKEY",
  intended_email: "raj@ironworks.in",
  expires_at: "2026-12-19T10:00:00Z", issued_at: "2026-12-05T10:00:00Z",
};

const renderPage = () =>
  render(
    <MemoryRouter>
      <ActivationRequests />
    </MemoryRouter>
  );

beforeEach(() => {
  vi.clearAllMocks();
  platformService.activationRequestStats.mockResolvedValue(stats);
  platformService.activationRequests.mockResolvedValue(page([row()]));
  platformService.activationRequest.mockResolvedValue(detail());
  platformService.updateActivationRequest.mockResolvedValue(detail());
  platformService.markActivationRequestContacted.mockResolvedValue(detail({ status: "CONTACTED" }));
  platformService.issueActivationKey.mockResolvedValue(issuedResponse);
  platformService.markActivationKeySent.mockResolvedValue(
    detail({ status: "ACTIVATION_KEY_ISSUED", activation_key_id: "key-9", key_sent_at: "2026-12-05T11:00:00Z", key_sent_by: "admin-1" })
  );
});

describe("Activation requests dashboard", () => {
  it("renders stats from the backend endpoint", async () => {
    renderPage();
    expect(await screen.findByText("Total")).toBeInTheDocument();
    expect(platformService.activationRequestStats).toHaveBeenCalled();
    expect(screen.getByText("6")).toBeInTheDocument();
    expect(screen.getAllByText("Under review").length).toBeGreaterThan(0);
    expect(screen.getAllByText("Key issued").length).toBeGreaterThan(0);
  });

  it("renders request rows with all required fields", async () => {
    renderPage();
    expect(await screen.findByText("Raj Owner")).toBeInTheDocument();
    expect(screen.getByText("Iron Works Gym")).toBeInTheDocument();
    expect(screen.getByText("raj@ironworks.in")).toBeInTheDocument();
    expect(screen.getByText("Delhi")).toBeInTheDocument();
  });

  it("passes search and status filters to the API", async () => {
    const user = userEvent.setup();
    renderPage();
    await screen.findByText("Raj Owner");
    await user.type(screen.getByLabelText("Search activation requests"), "iron");
    await user.click(screen.getByRole("button", { name: "Search" }));
    await waitFor(() =>
      expect(platformService.activationRequests).toHaveBeenCalledWith(
        expect.objectContaining({ q: "iron", page: 0 })
      )
    );
    await user.selectOptions(screen.getByLabelText("Filter by status"), "APPROVED");
    await waitFor(() =>
      expect(platformService.activationRequests).toHaveBeenCalledWith(
        expect.objectContaining({ status: "APPROVED" })
      )
    );
  });

  it("paginates via next button", async () => {
    platformService.activationRequests
      .mockResolvedValueOnce(page([row()], { total: 40, total_pages: 2 }))
      .mockResolvedValue(page([row({ id: "a2", full_name: "Second" })], { page: 1, total_pages: 2 }));
    const user = userEvent.setup();
    renderPage();
    await user.click(await screen.findByRole("button", { name: "Next" }));
    await waitFor(() =>
      expect(platformService.activationRequests).toHaveBeenCalledWith(expect.objectContaining({ page: 1 }))
    );
  });

  it("shows empty state when no requests", async () => {
    platformService.activationRequests.mockResolvedValue(page([]));
    renderPage();
    expect(await screen.findByText(/no activation requests yet/i)).toBeInTheDocument();
  });

  it("shows error state and retries", async () => {
    platformService.activationRequests.mockRejectedValueOnce(new Error("boom")).mockResolvedValue(page([row()]));
    const user = userEvent.setup();
    renderPage();
    expect(await screen.findByText("boom")).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Retry" }));
    expect(await screen.findByText("Raj Owner")).toBeInTheDocument();
  });
});

describe("Activation request detail", () => {
  it("opens detail with applicant data, message and valid actions only", async () => {
    const user = userEvent.setup();
    renderPage();
    await user.click(await screen.findByText("Raj Owner"));
    expect(await screen.findByText("Want billing + attendance")).toBeInTheDocument();
    expect(platformService.activationRequest).toHaveBeenCalledWith("a1");
    // NEW: CONTACTED / UNDER_REVIEW / REJECTED transitions + mark-contacted.
    // No APPROVED jump, no key issuance, no COMPLETED.
    expect(screen.getByRole("button", { name: "Mark Contacted" })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Mark Under review" })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Mark Rejected" })).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Mark Approved" })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /issue activation key/i })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Mark Completed" })).not.toBeInTheDocument();
  });

  it("shows event history", async () => {
    platformService.activationRequest.mockResolvedValue(detail({
      events: [
        { id: "ev1", event_type: "SUBMITTED", previous_status: null, new_status: "NEW", description: "Public submission", created_at: "2026-12-01T10:00:00Z" },
        { id: "ev2", event_type: "STATUS_CHANGED", previous_status: "NEW", new_status: "UNDER_REVIEW", description: "Status updated by platform admin", created_at: "2026-12-02T10:00:00Z" },
      ],
    }));
    const user = userEvent.setup();
    renderPage();
    await user.click(await screen.findByText("Raj Owner"));
    expect(await screen.findByText("Activity")).toBeInTheDocument();
    expect(screen.getByText("SUBMITTED")).toBeInTheDocument();
    expect(screen.getByText(/NEW → UNDER_REVIEW/)).toBeInTheDocument();
  });

  it("submits a status transition via PATCH", async () => {
    const user = userEvent.setup();
    renderPage();
    await user.click(await screen.findByText("Raj Owner"));
    await user.click(await screen.findByRole("button", { name: "Mark Under review" }));
    await waitFor(() =>
      expect(platformService.updateActivationRequest).toHaveBeenCalledWith("a1", { status: "UNDER_REVIEW" })
    );
  });

  it("adds an internal note", async () => {
    const user = userEvent.setup();
    renderPage();
    await user.click(await screen.findByText("Raj Owner"));
    await user.type(await screen.findByLabelText("Internal note"), "Verified gym registration");
    await user.click(screen.getByRole("button", { name: "Add note" }));
    await waitFor(() =>
      expect(platformService.updateActivationRequest).toHaveBeenCalledWith("a1", { note: "Verified gym registration" })
    );
  });

  it("hides actions for terminal REJECTED status", async () => {
    platformService.activationRequest.mockResolvedValue(detail({ status: "REJECTED" }));
    const user = userEvent.setup();
    renderPage();
    await user.click(await screen.findByText("Raj Owner"));
    await screen.findByText("Want billing + attendance");
    expect(screen.queryByRole("link", { name: /contact via email/i })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /mark as contacted/i })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /issue activation key/i })).not.toBeInTheDocument();
  });

  it("shows key metadata without any hash or raw key", async () => {
    platformService.activationRequest.mockResolvedValue(detail({
      status: "ACTIVATION_KEY_ISSUED",
      activation_key_id: "key-9",
      key: { id: "key-9", label: "Iron Works Gym", created_by: "admin-1", created_at: "2026-12-03T00:00:00Z", expires_at: "2026-12-17T00:00:00Z", redeemed_at: null, redeemed_by: null, revoked_at: null },
    }));
    const user = userEvent.setup();
    renderPage();
    await user.click(await screen.findByText("Raj Owner"));
    expect(await screen.findByText("Activation key")).toBeInTheDocument();
    expect(screen.getByText("key-9")).toBeInTheDocument();
    expect(screen.queryByText(/deadbeef|key_hash/i)).not.toBeInTheDocument();
    // No PATCH transitions from KEY_ISSUED; mailto + mark-key-sent still available.
    expect(screen.queryByRole("button", { name: "Mark Contacted" })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /^Mark (Under review|Approved|Rejected)/ })).not.toBeInTheDocument();
    expect(screen.getByRole("link", { name: /contact via email/i })).toBeInTheDocument();
  });
});

describe("Key issuance", () => {
  it("shows issue action only for APPROVED without linked key", async () => {
    platformService.activationRequest.mockResolvedValue(detail({ status: "APPROVED" }));
    const user = userEvent.setup();
    renderPage();
    await user.click(await screen.findByText("Raj Owner"));
    expect(await screen.findByRole("button", { name: /issue activation key/i })).toBeInTheDocument();
    // APPROVED PATCH actions: only REJECTED.
    expect(screen.getByRole("button", { name: "Mark Rejected" })).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Mark Approved" })).not.toBeInTheDocument();
  });

  it("hides issue action when a key is already linked", async () => {
    platformService.activationRequest.mockResolvedValue(detail({ status: "APPROVED", activation_key_id: "key-x" }));
    const user = userEvent.setup();
    renderPage();
    await user.click(await screen.findByText("Raj Owner"));
    await screen.findByText("Want billing + attendance");
    await waitFor(() => expect(screen.queryByRole("button", { name: /issue activation key/i })).not.toBeInTheDocument());
  });

  it("requires confirmation, then shows the raw key exactly once", async () => {
    platformService.activationRequest
      .mockResolvedValueOnce(detail({ status: "APPROVED" }))
      .mockResolvedValue(detail({ status: "ACTIVATION_KEY_ISSUED", activation_key_id: "key-9" }));
    const user = userEvent.setup();
    renderPage();
    await user.click(await screen.findByText("Raj Owner"));
    await user.click(await screen.findByRole("button", { name: /issue activation key/i }));
    expect(platformService.issueActivationKey).not.toHaveBeenCalled();
    expect(screen.getByText(/bound to raj@ironworks\.in/i)).toBeInTheDocument();
    expect(screen.getByText("once")).toBeInTheDocument(); // "shown once" bullet (<strong> splits text)
    await user.click(screen.getByRole("button", { name: /confirm issuance/i }));
    await waitFor(() => expect(platformService.issueActivationKey).toHaveBeenCalledWith("a1"));
    expect(await screen.findByText("gympro_own_SECRETRAWKEY")).toBeInTheDocument();
    expect(screen.getByText(/shown only once/i)).toBeInTheDocument();
  });

  it("copies the raw key to clipboard", async () => {
    const writeText = vi.fn().mockResolvedValue(undefined);
    platformService.activationRequest
      .mockResolvedValueOnce(detail({ status: "APPROVED" }))
      .mockResolvedValue(detail({ status: "ACTIVATION_KEY_ISSUED", activation_key_id: "key-9" }));
    const user = userEvent.setup();
    // After setup(): user-event installs its own clipboard stub during setup.
    Object.defineProperty(navigator, "clipboard", { value: { writeText }, configurable: true });
    renderPage();
    await user.click(await screen.findByText("Raj Owner"));
    await user.click(await screen.findByRole("button", { name: /issue activation key/i }));
    await user.click(screen.getByRole("button", { name: /confirm issuance/i }));
    await user.click(await screen.findByRole("button", { name: "Copy" }));
    expect(writeText).toHaveBeenCalledWith("gympro_own_SECRETRAWKEY");
    expect(await screen.findByText("Copied!")).toBeInTheDocument();
  });

  it("does not persist the raw key to web storage", async () => {
    const setItem = vi.spyOn(Storage.prototype, "setItem");
    platformService.activationRequest
      .mockResolvedValueOnce(detail({ status: "APPROVED" }))
      .mockResolvedValue(detail({ status: "ACTIVATION_KEY_ISSUED", activation_key_id: "key-9" }));
    const user = userEvent.setup();
    renderPage();
    await user.click(await screen.findByText("Raj Owner"));
    await user.click(await screen.findByRole("button", { name: /issue activation key/i }));
    await user.click(screen.getByRole("button", { name: /confirm issuance/i }));
    await screen.findByText("gympro_own_SECRETRAWKEY");
    const calls = setItem.mock.calls.flat().join(" ");
    expect(calls).not.toContain("gympro_own_SECRETRAWKEY");
    setItem.mockRestore();
  });

  it("prevents duplicate issuance submissions while busy", async () => {
    let resolveIssue;
    platformService.issueActivationKey.mockReturnValue(new Promise((r) => (resolveIssue = r)));
    platformService.activationRequest.mockResolvedValue(detail({ status: "APPROVED" }));
    const user = userEvent.setup();
    renderPage();
    await user.click(await screen.findByText("Raj Owner"));
    await user.click(await screen.findByRole("button", { name: /issue activation key/i }));
    const confirm = screen.getByRole("button", { name: /confirm issuance/i });
    await user.click(confirm);
    await user.click(confirm);
    expect(platformService.issueActivationKey).toHaveBeenCalledTimes(1);
    resolveIssue(issuedResponse);
  });

  it("on ambiguous failure refreshes detail instead of auto-retrying", async () => {
    platformService.issueActivationKey.mockRejectedValue(new Error("network timeout"));
    platformService.activationRequest
      .mockResolvedValueOnce(detail({ status: "APPROVED" }))
      .mockResolvedValue(detail({ status: "ACTIVATION_KEY_ISSUED", activation_key_id: "key-9" }));
    const user = userEvent.setup();
    renderPage();
    await user.click(await screen.findByText("Raj Owner"));
    await user.click(await screen.findByRole("button", { name: /issue activation key/i }));
    await user.click(screen.getByRole("button", { name: /confirm issuance/i }));
    expect(await screen.findByText(/network timeout/i)).toBeInTheDocument();
    // Detail refreshed → now KEY_ISSUED, issue button gone, no raw key shown.
    await waitFor(() => expect(screen.queryByRole("button", { name: /issue activation key/i })).not.toBeInTheDocument());
    expect(screen.queryByText("gympro_own_SECRETRAWKEY")).not.toBeInTheDocument();
    expect(platformService.issueActivationKey).toHaveBeenCalledTimes(1);
  });
});

describe("Manual contact + mailto", () => {
  it("buildActivationMailto prefills recipient, subject and body", () => {
    const href = buildActivationMailto(detail());
    expect(href.startsWith("mailto:raj%40ironworks.in?")).toBe(true);
    expect(decodeURIComponent(href)).toContain("subject=Following up on your GymPro activation request");
    expect(decodeURIComponent(href)).toContain("Hello Raj Owner,");
    expect(decodeURIComponent(href)).toContain("Iron Works Gym");
  });

  it("mailto does not call mark-contacted", async () => {
    const user = userEvent.setup();
    renderPage();
    await user.click(await screen.findByText("Raj Owner"));
    const mailto = await screen.findByRole("link", { name: /contact via email/i });
    await user.click(mailto);
    expect(platformService.markActivationRequestContacted).not.toHaveBeenCalled();
  });

  it("requires confirmation before mark-contacted", async () => {
    const user = userEvent.setup();
    renderPage();
    await user.click(await screen.findByText("Raj Owner"));
    await user.click(await screen.findByRole("button", { name: "Mark as contacted" }));
    expect(platformService.markActivationRequestContacted).not.toHaveBeenCalled();
    await user.click(screen.getByRole("button", { name: /yes, mark as contacted/i }));
    await waitFor(() => expect(platformService.markActivationRequestContacted).toHaveBeenCalledWith("a1"));
  });
});

describe("Key delivery email + mark-key-sent", () => {
  const issuedDetail = () => detail({
    status: "ACTIVATION_KEY_ISSUED",
    activation_key_id: "key-9",
    key: { id: "key-9", label: "Iron Works Gym", created_by: "admin-1", created_at: "2026-12-03T00:00:00Z", expires_at: "2026-12-17T00:00:00Z", redeemed_at: null, redeemed_by: null, revoked_at: null },
  });

  it("buildKeyDeliveryMailto contains key, binding, expiry and instructions", () => {
    const href = buildKeyDeliveryMailto(detail(), issuedResponse);
    const decoded = decodeURIComponent(href);
    expect(href.startsWith("mailto:raj%40ironworks.in?")).toBe(true);
    expect(decoded).toContain("subject=Your GymPro Activation Key");
    expect(decoded).toContain("gympro_own_SECRETRAWKEY");
    expect(decoded).toContain("exclusively linked to raj@ironworks.in");
    expect(decoded).toContain("Verify your email address");
    expect(decoded).toContain("redeemed once");
    expect(decoded).toContain("GymPro Team");
    expect(decoded).not.toContain("noreply@"); // no invented sender
  });

  it("buildKeyDeliveryMailto degrades gracefully with missing fields", () => {
    const href = buildKeyDeliveryMailto({ full_name: "", organization_name: "", email: "" }, { key: "K", intended_email: "a@b.c", expires_at: null });
    const decoded = decodeURIComponent(href);
    expect(decoded).toContain("Hello there,");
    expect(decoded).toContain("your gym");
    expect(decoded).toContain("K");
  });

  it("shows Prepare Activation Email only with the one-time issued key", async () => {
    platformService.activationRequest
      .mockResolvedValueOnce(detail({ status: "APPROVED" }))
      .mockResolvedValue(issuedDetail());
    const user = userEvent.setup();
    renderPage();
    await user.click(await screen.findByText("Raj Owner"));
    // Before issuance: no delivery section.
    expect(screen.queryByRole("link", { name: /prepare activation email/i })).not.toBeInTheDocument();
    await user.click(await screen.findByRole("button", { name: /issue activation key/i }));
    await user.click(screen.getByRole("button", { name: /confirm issuance/i }));
    const mail = await screen.findByRole("link", { name: /prepare activation email/i });
    expect(mail).toHaveAttribute("href", expect.stringContaining("mailto:raj%40ironworks.in"));
    expect(decodeURIComponent(mail.getAttribute("href"))).toContain("gympro_own_SECRETRAWKEY");
    // Opening the draft calls nothing.
    await user.click(mail);
    expect(platformService.markActivationKeySent).not.toHaveBeenCalled();
    expect(platformService.updateActivationRequest).not.toHaveBeenCalled();
  });

  it("requires explicit confirmation before mark-key-sent", async () => {
    platformService.activationRequest.mockResolvedValue(issuedDetail());
    const user = userEvent.setup();
    renderPage();
    await user.click(await screen.findByText("Raj Owner"));
    await user.click(await screen.findByRole("button", { name: "Mark key as sent" }));
    expect(platformService.markActivationKeySent).not.toHaveBeenCalled();
    expect(screen.getByText(/personally sent the activation key/i)).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: /confirm key sent/i }));
    await waitFor(() => expect(platformService.markActivationKeySent).toHaveBeenCalledWith("a1"));
  });

  it("shows sent timestamp after marking and hides the action", async () => {
    platformService.activationRequest.mockResolvedValue(issuedDetail());
    const user = userEvent.setup();
    renderPage();
    await user.click(await screen.findByText("Raj Owner"));
    await user.click(await screen.findByRole("button", { name: "Mark key as sent" }));
    await user.click(screen.getByRole("button", { name: /confirm key sent/i }));
    await waitFor(() => expect(screen.getByText(/marked sent/i)).toBeInTheDocument());
    expect(screen.queryByRole("button", { name: "Mark key as sent" })).not.toBeInTheDocument();
  });

  it("prevents duplicate mark-key-sent submissions while busy", async () => {
    let resolveSent;
    platformService.markActivationKeySent.mockReturnValue(new Promise((r) => (resolveSent = r)));
    platformService.activationRequest.mockResolvedValue(issuedDetail());
    const user = userEvent.setup();
    renderPage();
    await user.click(await screen.findByText("Raj Owner"));
    await user.click(await screen.findByRole("button", { name: "Mark key as sent" }));
    const confirm = screen.getByRole("button", { name: /confirm key sent/i });
    await user.click(confirm);
    await user.click(confirm);
    expect(platformService.markActivationKeySent).toHaveBeenCalledTimes(1);
    resolveSent(detail({ status: "ACTIVATION_KEY_ISSUED", activation_key_id: "key-9", key_sent_at: "2026-12-05T11:00:00Z" }));
  });

  it("shows backend error when mark-key-sent fails", async () => {
    platformService.markActivationKeySent.mockRejectedValue(new Error("key already marked as sent"));
    platformService.activationRequest.mockResolvedValue(issuedDetail());
    const user = userEvent.setup();
    renderPage();
    await user.click(await screen.findByText("Raj Owner"));
    await user.click(await screen.findByRole("button", { name: "Mark key as sent" }));
    await user.click(screen.getByRole("button", { name: /confirm key sent/i }));
    expect(await screen.findByText(/key already marked as sent/i)).toBeInTheDocument();
  });

  it("hides mark-sent when key_sent_at already populated or status wrong", async () => {
    platformService.activationRequest.mockResolvedValue(
      detail({ status: "ACTIVATION_KEY_ISSUED", activation_key_id: "key-9", key_sent_at: "2026-12-04T00:00:00Z", key_sent_by: "admin-0" })
    );
    const user = userEvent.setup();
    renderPage();
    await user.click(await screen.findByText("Raj Owner"));
    await screen.findByText(/marked sent/i);
    expect(screen.queryByRole("button", { name: "Mark key as sent" })).not.toBeInTheDocument();
    // APPROVED (no key yet) shows neither delivery block nor mark-sent.
    platformService.activationRequest.mockResolvedValue(detail({ status: "APPROVED" }));
    await user.click(screen.getByRole("button", { name: "Close" }));
    await user.click(await screen.findByText("Raj Owner"));
    await screen.findByText("Want billing + attendance");
    expect(screen.queryByRole("button", { name: "Mark key as sent" })).not.toBeInTheDocument();
  });

  it("does not offer delivery UI for COMPLETED requests", async () => {
    platformService.activationRequest.mockResolvedValue(
      detail({ status: "COMPLETED", activation_key_id: "key-9", key_sent_at: "2026-12-04T00:00:00Z" })
    );
    const user = userEvent.setup();
    renderPage();
    await user.click(await screen.findByText("Raj Owner"));
    await screen.findByText("Want billing + attendance");
    expect(screen.queryByRole("button", { name: "Mark key as sent" })).not.toBeInTheDocument();
    expect(screen.queryByRole("link", { name: /prepare activation email/i })).not.toBeInTheDocument();
  });
});

describe("Platform admin access", () => {
  it("shows Activation Requests nav item for platform admins", () => {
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
    expect(screen.getByRole("link", { name: "Activation Requests" })).toHaveAttribute("href", "/platform/activation-requests");
    expect(screen.getByRole("link", { name: "Contact Enquiries" })).toHaveAttribute("href", "/platform/enquiries");
    expect(screen.getByRole("link", { name: "Activation Keys" })).toHaveAttribute("href", "/platform/activation-keys");
  });

  it("redirects non-admin users away from /platform", () => {
    useAuth.mockReturnValue({ user: { platformAdmin: false }, isLoading: false, logout: vi.fn() });
    render(
      <MemoryRouter initialEntries={["/platform/activation-requests"]}>
        <Routes>
          <Route path="/platform" element={<PlatformLayout />}>
            <Route path="activation-requests" element={<div>activation page</div>} />
          </Route>
          <Route path="/" element={<div>home</div>} />
        </Routes>
      </MemoryRouter>
    );
    expect(screen.queryByText("activation page")).not.toBeInTheDocument();
    expect(screen.getByText("home")).toBeInTheDocument();
  });
});
