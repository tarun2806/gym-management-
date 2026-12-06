import { describe, it, expect, vi, beforeEach } from "vitest";
import { render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";

const memberList = vi.fn();
const inviteList = vi.fn();
const inviteCreate = vi.fn();
const inviteRevoke = vi.fn();
const inviteLink = vi.fn();
const inviteResend = vi.fn();
const inviteCreateAccount = vi.fn();
const apiMock = vi.fn();

vi.mock("../../../contexts/OrganizationContext", () => ({
  useOrganization: () => ({ currentOrganization: { id: "org1", name: "Power Fitness" }, isLoading: false })
}));

vi.mock("../../../lib/services", () => ({
  memberService: {
    list: (...a) => memberList(...a),
    create: vi.fn(),
    update: vi.fn(),
    remove: vi.fn()
  },
  memberInviteService: {
    list: (...a) => inviteList(...a),
    create: (...a) => inviteCreate(...a),
    revoke: (...a) => inviteRevoke(...a),
    link: (...a) => inviteLink(...a),
    resend: (...a) => inviteResend(...a),
    createAccount: (...a) => inviteCreateAccount(...a),
    preview: vi.fn()
  },
  trainerService: { list: vi.fn().mockResolvedValue([]) },
  planService: { list: vi.fn().mockResolvedValue([]) }
}));

vi.mock("../../../lib/api", () => ({
  api: (...a) => apiMock(...a),
  ApiError: class ApiError extends Error {}
}));

import Members from "../Members";

const FUTURE = "2999-01-01T00:00:00.000Z";
const PAST = "2000-01-01T00:00:00.000Z";

const members = [
  { id: "m1", name: "Bhargavi", email: "bha@x.com", phone: "1", membership_type: "Basic", status: "Active", join_date: "2024-01-01", trainer_id: null },
  { id: "m2", name: "Shilpa", email: "shi@x.com", phone: "2", membership_type: "Premium", status: "Active", join_date: "2024-01-02", trainer_id: null },
  { id: "m3", name: "Tarun", email: "tar@x.com", phone: "3", membership_type: "Basic", status: "Active", join_date: "2024-01-03", trainer_id: null },
  { id: "m4", name: "Lohith", email: "loh@x.com", phone: "4", membership_type: "VIP", status: "Pending", join_date: "2024-01-04", trainer_id: null }
];

const hist = (id, status) => ({
  id, member_id: "", invite_role: "member", invite_email: "", branch_id: "",
  expires_at: PAST, redeemed_at: "", revoked_at: PAST, created_at: PAST,
  link_available: false, status, history: []
});

// Shape returned by GET /api/member-invitations?group=current: one current row
// per member plus the older attempts embedded in `history`.
const invitations = [
  {
    id: "inv-p1", member_id: "m1", invite_role: "member", invite_email: "bha@x.com",
    branch_id: "", expires_at: FUTURE, redeemed_at: "", revoked_at: "",
    created_at: "2024-02-01T00:00:00.000Z", link_available: true, status: "pending",
    history: [{ ...hist("inv-h1", "revoked"), member_id: "m1", invite_email: "bha@x.com" }]
  },
  {
    id: "inv-r1", member_id: "m2", invite_role: "member", invite_email: "shi@x.com",
    branch_id: "", expires_at: FUTURE, redeemed_at: "2024-02-10T00:00:00.000Z", revoked_at: "",
    created_at: "2024-02-05T00:00:00.000Z", link_available: true, status: "redeemed",
    history: []
  },
  {
    id: "inv-v1", member_id: "m3", invite_role: "member", invite_email: "tar@x.com",
    branch_id: "", expires_at: FUTURE, redeemed_at: "", revoked_at: "2024-02-08T00:00:00.000Z",
    created_at: "2024-02-06T00:00:00.000Z", link_available: true, status: "revoked",
    history: [{ ...hist("inv-h3", "expired"), member_id: "m3", invite_email: "tar@x.com" }]
  },
  {
    id: "inv-e1", member_id: "m4", invite_role: "member", invite_email: "loh@x.com",
    branch_id: "", expires_at: PAST, redeemed_at: "", revoked_at: "",
    created_at: "2024-01-20T00:00:00.000Z", link_available: true, status: "expired",
    history: []
  }
];

// The invitations card renders before the members table, so tables[0] is ours.
const inviteTable = (container) => container.querySelectorAll("table")[0];
const inviteRows = (container) => [...inviteTable(container).querySelectorAll("tbody tr")];
const rowFor = (container, name) =>
  inviteRows(container).find((tr) => tr.textContent.includes(name));

async function renderPage() {
  const utils = render(<Members />);
  await waitFor(() => expect(inviteList).toHaveBeenCalled());
  await waitFor(() => expect(screen.getByText("Member Invitations")).toBeInTheDocument());
  // default filter = pending → exactly one invitation row
  await waitFor(() => expect(inviteRows(utils.container)).toHaveLength(1));
  return utils;
}

beforeEach(() => {
  memberList.mockResolvedValue(members);
  inviteList.mockResolvedValue(invitations);
  inviteCreate.mockResolvedValue({ id: "inv-new", token: "gympro_mem_new", expires_at: FUTURE });
  inviteRevoke.mockResolvedValue({ id: "x", revoked: true });
  inviteLink.mockResolvedValue({ id: "inv-p1", token: "gympro_mem_link" });
  inviteResend.mockResolvedValue({ id: "inv-p1", token: "gympro_mem_resend", expires_at: FUTURE });
  inviteCreateAccount.mockResolvedValue({ id: "inv-acc", token: "gympro_mem_acc", expires_at: FUTURE });
  apiMock.mockResolvedValue([]);
  vi.stubGlobal("confirm", vi.fn(() => true));
  Object.defineProperty(navigator, "clipboard", {
    value: { writeText: vi.fn().mockResolvedValue() },
    configurable: true
  });
});

describe("Members — invitation table", () => {
  it("requests only member invitations from the server", async () => {
    await renderPage();
    expect(inviteList).toHaveBeenCalledWith({ orgId: "org1" }, { group: "current", role: "member" });
  });

  it("shows one pending row per member with the full pending action set", async () => {
    const { container } = await renderPage();
    const row = within(rowFor(container, "Bhargavi"));
    expect(row.getByText("Pending")).toBeInTheDocument();
    expect(row.getByRole("button", { name: /copy link/i })).toBeInTheDocument();
    expect(row.getByRole("button", { name: /^resend$/i })).toBeInTheDocument();
    expect(row.getByRole("button", { name: /^revoke$/i })).toBeInTheDocument();
    expect(row.getByRole("button", { name: /history/i })).toBeInTheDocument();
    expect(row.getByText(/1 prior attempt/)).toBeInTheDocument();
  });

  it("renders one row per member under All — history stays collapsed", async () => {
    const { container } = await renderPage();
    await userEvent.click(screen.getByRole("button", { name: /^All\d+$/ }));
    await waitFor(() => expect(inviteRows(container)).toHaveLength(4));
    const table = within(inviteTable(container));
    for (const name of ["Bhargavi", "Shilpa", "Tarun", "Lohith"]) {
      expect(table.getAllByText(name)).toHaveLength(1);
    }
    // status badges for every lifecycle state
    for (const s of ["Pending", "Redeemed", "Revoked", "Expired"]) {
      expect(table.getByText(s)).toBeInTheDocument();
    }
  });

  it("resend calls the service with the row's invitation id", async () => {
    const { container } = await renderPage();
    await userEvent.click(within(rowFor(container, "Bhargavi")).getByRole("button", { name: /^resend$/i }));
    await waitFor(() => expect(inviteResend).toHaveBeenCalledWith({ orgId: "org1" }, "inv-p1"));
  });

  it("revoke asks for confirmation then calls the service with the row's id", async () => {
    const { container } = await renderPage();
    await userEvent.click(within(rowFor(container, "Bhargavi")).getByRole("button", { name: /^revoke$/i }));
    expect(confirm).toHaveBeenCalled();
    await waitFor(() => expect(inviteRevoke).toHaveBeenCalledWith({ orgId: "org1" }, "inv-p1"));
  });

  it("copy link fetches the token and writes the invite URL to the clipboard", async () => {
    const { container } = await renderPage();
    await userEvent.click(within(rowFor(container, "Bhargavi")).getByRole("button", { name: /copy link/i }));
    await waitFor(() => expect(inviteLink).toHaveBeenCalledWith({ orgId: "org1" }, "inv-p1"));
    await waitFor(() => expect(navigator.clipboard.writeText).toHaveBeenCalledWith(expect.stringContaining("gympro_mem_link")));
  });

  it("redeemed rows offer View member which opens the member profile", async () => {
    const { container } = await renderPage();
    await userEvent.click(screen.getByRole("button", { name: /^All\d+$/ }));
    await waitFor(() => expect(inviteRows(container)).toHaveLength(4));
    const row = within(rowFor(container, "Shilpa"));
    expect(row.getByText("Redeemed")).toBeInTheDocument();
    await userEvent.click(row.getByRole("button", { name: /view member/i }));
    await waitFor(() => expect(apiMock).toHaveBeenCalledWith(
      expect.stringContaining("/api/members/subscriptions?member_id=m2"),
      expect.objectContaining({ scope: { orgId: "org1" } })
    ));
    await waitFor(() => expect(screen.getAllByText("Shilpa").length).toBeGreaterThan(1)); // modal + table
  });

  it("revoked rows offer Send new invitation which creates a fresh invite", async () => {
    const { container } = await renderPage();
    await userEvent.click(screen.getByRole("button", { name: /^All\d+$/ }));
    await waitFor(() => expect(inviteRows(container)).toHaveLength(4));
    const row = within(rowFor(container, "Tarun"));
    expect(row.getByText("Revoked")).toBeInTheDocument();
    // invite lifecycle is shown separately from the member's gym status
    expect(row.getByText(/Member: Active/)).toBeInTheDocument();
    await userEvent.click(row.getByRole("button", { name: /send new invitation/i }));
    await waitFor(() => expect(inviteCreate).toHaveBeenCalledWith({ orgId: "org1" }, "m3"));
  });

  it("expired rows offer Resend and Revoke but not Copy link", async () => {
    const { container } = await renderPage();
    await userEvent.click(screen.getByRole("button", { name: /^All\d+$/ }));
    await waitFor(() => expect(inviteRows(container)).toHaveLength(4));
    const row = within(rowFor(container, "Lohith"));
    expect(row.getByText("Expired")).toBeInTheDocument();
    expect(row.getByRole("button", { name: /^resend$/i })).toBeInTheDocument();
    expect(row.getByRole("button", { name: /^revoke$/i })).toBeInTheDocument();
    expect(row.queryByRole("button", { name: /copy link/i })).not.toBeInTheDocument();
  });

  it("expands invitation history for a row without adding member rows", async () => {
    const { container } = await renderPage();
    await userEvent.click(within(rowFor(container, "Bhargavi")).getByRole("button", { name: /history/i }));
    await waitFor(() => expect(screen.getByText("Invitation history")).toBeInTheDocument());
    // expanded detail row shows the prior revoked attempt
    const detail = inviteRows(container)[1];
    expect(within(detail).getByText("Revoked")).toBeInTheDocument();
    // still only one member row + one history row — no duplicate member entries
    expect(inviteRows(container)).toHaveLength(2);
  });
});
