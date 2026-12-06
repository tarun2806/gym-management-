import { describe, it, expect, vi, beforeEach } from "vitest";
import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";

const trainerList = vi.fn();
const inviteList = vi.fn();
const inviteLink = vi.fn();
const inviteResend = vi.fn();
const inviteRevoke = vi.fn();
const inviteCreateAccount = vi.fn();

vi.mock("../../../contexts/OrganizationContext", () => ({
  useOrganization: () => ({ currentOrganization: { id: "org1", name: "Power Fitness" }, isLoading: false })
}));

vi.mock("../../../lib/services", () => ({
  trainerService: {
    list: (...a) => trainerList(...a),
    create: vi.fn(),
    update: vi.fn(),
    remove: vi.fn()
  },
  memberInviteService: {
    list: (...a) => inviteList(...a),
    link: (...a) => inviteLink(...a),
    resend: (...a) => inviteResend(...a),
    revoke: (...a) => inviteRevoke(...a),
    createAccount: (...a) => inviteCreateAccount(...a)
  }
}));

import Trainers from "../Trainers";

const FUTURE = "2999-01-01T00:00:00.000Z";
const PAST = "2000-01-01T00:00:00.000Z";

const trainers = [
  { id: "tr1", name: "Coach One", email: "coach1@x.com", phone: "1", specialization: "Strength", experience: "5y", rating: 5, status: "Active", location: "Main", bio: "", hourly_rate: 60 },
  { id: "tr2", name: "Coach Two", email: "coach2@x.com", phone: "2", specialization: "Yoga", experience: "3y", rating: 4, status: "Active", location: "Studio", bio: "", hourly_rate: 45 }
];

const inviteRow = (over = {}) => ({
  id: "inv-t1", member_id: "", trainer_id: "tr1", invite_role: "trainer",
  invite_email: "coach1@x.com", branch_id: "br1",
  expires_at: FUTURE, redeemed_at: "", revoked_at: "", created_at: PAST,
  link_available: true, status: "pending", history: [], ...over
});

const renderPage = async () => {
  render(<Trainers />);
  await screen.findByText("Coach One");
};

const openInviteFor = async (name) => {
  const card = screen.getByText(name).closest("div.rounded-2xl");
  const btn = card.querySelector('button[title="Invitation link"]');
  await userEvent.click(btn);
};

describe("Trainers invitation links", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    trainerList.mockResolvedValue(trainers);
    inviteList.mockResolvedValue([]);
    inviteLink.mockResolvedValue({ id: "inv-t1", token: "gympro_mem_abc", expires_at: FUTURE });
    inviteResend.mockResolvedValue({ id: "inv-t1", token: "gympro_mem_new", expires_at: FUTURE, email_sent: true });
    inviteRevoke.mockResolvedValue({ id: "inv-t1", revoked: true });
    inviteCreateAccount.mockResolvedValue({ id: "inv-new", token: "gympro_mem_new2", expires_at: FUTURE, email_sent: true, reused: false });
    vi.stubGlobal("confirm", vi.fn(() => true));
    Object.defineProperty(navigator, "clipboard", {
      value: { writeText: vi.fn().mockResolvedValue() }, configurable: true
    });
  });

  it("requests only trainer invitations from the server", async () => {
    await renderPage();
    await waitFor(() => expect(inviteList).toHaveBeenCalledWith(
      { orgId: "org1" }, { group: "current", role: "trainer" }));
  });

  it("shows invitation status badge on the trainer card", async () => {
    inviteList.mockResolvedValue([inviteRow()]);
    await renderPage();
    expect(await screen.findByText("Invite: Pending")).toBeInTheDocument();
    // Coach Two has no invite — no badge
    const badges = screen.getAllByText(/Invite:/);
    expect(badges).toHaveLength(1);
  });

  it("opens modal with trainer details and fetches pending link via dedicated endpoint", async () => {
    inviteList.mockResolvedValue([inviteRow()]);
    await renderPage();
    await openInviteFor("Coach One");

    expect(await screen.findByText("Trainer Invitation")).toBeInTheDocument();
    expect(screen.getByText("coach1@x.com")).toBeInTheDocument();
    expect(screen.getByText("Pending")).toBeInTheDocument();
    await waitFor(() => expect(inviteLink).toHaveBeenCalledWith({ orgId: "org1" }, "inv-t1"));
    const input = await screen.findByDisplayValue(/gympro_mem_abc/);
    expect(input.value).toContain("token=gympro_mem_abc");
  });

  it("copies the invitation link to clipboard", async () => {
    inviteList.mockResolvedValue([inviteRow()]);
    await renderPage();
    await openInviteFor("Coach One");
    const copyBtn = await screen.findByRole("button", { name: /copy/i });
    await waitFor(() => expect(copyBtn).toBeEnabled());
    await userEvent.click(copyBtn);
    await waitFor(() => expect(navigator.clipboard.writeText).toHaveBeenCalledWith(expect.stringContaining("gympro_mem_abc")));
    expect(await screen.findByText("Copied")).toBeInTheDocument();
  });

  it("redeemed invitation shows accepted status and never fetches a token", async () => {
    inviteList.mockResolvedValue([inviteRow({ status: "redeemed", redeemed_at: FUTURE, link_available: false })]);
    await renderPage();
    await openInviteFor("Coach One");

    expect(await screen.findByText("Redeemed")).toBeInTheDocument();
    expect(screen.getByText(/already created their account/)).toBeInTheDocument();
    expect(inviteLink).not.toHaveBeenCalled();
    expect(screen.queryByRole("button", { name: /copy/i })).not.toBeInTheDocument();
  });

  it("expired invitation offers resend", async () => {
    // Model the backend truthfully: after resend the invite is pending again.
    let rows = [inviteRow({ status: "expired", expires_at: PAST, link_available: false })];
    inviteList.mockImplementation(() => Promise.resolve(rows));
    inviteResend.mockImplementation(() => {
      rows = [inviteRow({ status: "pending" })];
      return Promise.resolve({ id: "inv-t1", token: "gympro_mem_new", expires_at: FUTURE, email_sent: true });
    });
    // After rotation the /link endpoint serves the new token.
    inviteLink.mockResolvedValue({ id: "inv-t1", token: "gympro_mem_new", expires_at: FUTURE });
    await renderPage();
    await openInviteFor("Coach One");

    expect(await screen.findByText("Expired")).toBeInTheDocument();
    const resend = screen.getByRole("button", { name: /resend invitation/i });
    await userEvent.click(resend);
    await waitFor(() => expect(inviteResend).toHaveBeenCalledWith({ orgId: "org1" }, "inv-t1"));
    expect(await screen.findByText("Invitation resent with a fresh link.")).toBeInTheDocument();
    // Fresh token from resend is displayed as the new link
    await waitFor(() => expect(screen.getByDisplayValue(/gympro_mem_new/)).toBeInTheDocument());
  });

  it("revoked invitation offers a fresh invitation instead of resend", async () => {
    inviteList.mockResolvedValue([inviteRow({ status: "revoked", revoked_at: FUTURE, link_available: false })]);
    await renderPage();
    await openInviteFor("Coach One");

    expect(await screen.findByText("Revoked")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /resend invitation/i })).not.toBeInTheDocument();
    const send = screen.getByRole("button", { name: /send invitation/i });
    await userEvent.click(send);
    await waitFor(() => expect(inviteCreateAccount).toHaveBeenCalledWith({ orgId: "org1" },
      expect.objectContaining({ role: "trainer", trainer_id: "tr1", email: "coach1@x.com" })));
  });

  it("revoke calls the revoke endpoint and refreshes", async () => {
    inviteList.mockResolvedValue([inviteRow()]);
    await renderPage();
    await openInviteFor("Coach One");
    const revoke = await screen.findByRole("button", { name: /^revoke$/i });
    await userEvent.click(revoke);
    await waitFor(() => expect(inviteRevoke).toHaveBeenCalledWith({ orgId: "org1" }, "inv-t1"));
    await waitFor(() => expect(inviteList).toHaveBeenCalledTimes(2));
  });

  it("trainer without invitation sees empty state and can send one", async () => {
    await renderPage();
    await openInviteFor("Coach Two");

    expect(await screen.findByText(/no invitation found/i)).toBeInTheDocument();
    const send = screen.getByRole("button", { name: /send invitation/i });
    await userEvent.click(send);
    await waitFor(() => expect(inviteCreateAccount).toHaveBeenCalledWith({ orgId: "org1" },
      expect.objectContaining({ role: "trainer", trainer_id: "tr2", email: "coach2@x.com" })));
  });

  it("falls back to email match for legacy invites without trainer_id", async () => {
    inviteList.mockResolvedValue([inviteRow({ trainer_id: "", invite_email: "COACH1@X.COM" })]);
    await renderPage();
    expect(await screen.findByText("Invite: Pending")).toBeInTheDocument();
  });

  it("does not show another trainer's invitation on the wrong card", async () => {
    // invite bound to tr1 only — tr2 card must show no badge and no modal invite
    inviteList.mockResolvedValue([inviteRow()]);
    await renderPage();
    await waitFor(() => expect(screen.getAllByText(/Invite:/)).toHaveLength(1));
    await openInviteFor("Coach Two");
    expect(await screen.findByText(/no invitation found/i)).toBeInTheDocument();
  });
});
