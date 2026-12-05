import { describe, it, expect, vi, beforeEach } from "vitest";
import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemberRedeem } from "../Login";
import { memberInviteService } from "../../../lib/services";
import { api } from "../../../lib/api";

vi.mock("../../../lib/services", () => ({
  memberInviteService: { preview: vi.fn() }
}));
vi.mock("../../../lib/api", () => ({ api: vi.fn() }));

const baseProps = {
  token: "gympro_mem_tok",
  setToken: vi.fn(),
  busy: false,
  setBusy: vi.fn(),
  error: "",
  setError: vi.fn(),
  done: false,
  setDone: vi.fn(),
  authenticated: true,
  userEmail: "member@x.com",
  onSignOut: vi.fn(),
  onExit: vi.fn()
};

const pendingPreview = {
  organization_name: "Power Fitness",
  member_name: "Member One",
  invite_email: "member@x.com",
  invite_role: "member",
  status: "pending",
  expires_at: "2026-12-12T00:00:00Z"
};

describe("MemberRedeem identity binding", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    memberInviteService.preview.mockResolvedValue(pendingPreview);
  });

  it("shows gym, member and email details and enables Join on match", async () => {
    render(<MemberRedeem {...baseProps} />);
    await waitFor(() => expect(screen.getByText(/Power Fitness/)).toBeInTheDocument());
    expect(screen.getByText("Member One")).toBeInTheDocument();
    expect(screen.getAllByText("member@x.com").length).toBeGreaterThan(0);
    expect(screen.getByRole("button", { name: /join gym/i })).toBeEnabled();
  });

  it("warns and disables Join when signed-in email differs", async () => {
    memberInviteService.preview.mockResolvedValue({ ...pendingPreview, invite_email: "other@x.com" });
    render(<MemberRedeem {...baseProps} userEmail="member@x.com" />);
    await waitFor(() => expect(screen.getAllByText(/issued for/).length).toBeGreaterThan(0));
    expect(screen.getByRole("button", { name: /join gym/i })).toBeDisabled();
    expect(screen.getByText(/sign out and use the correct account/i)).toBeInTheDocument();
  });

  it("matches emails case-insensitively", async () => {
    memberInviteService.preview.mockResolvedValue({ ...pendingPreview, invite_email: "MEMBER@X.COM" });
    render(<MemberRedeem {...baseProps} userEmail="member@x.com" />);
    await waitFor(() => expect(screen.getByText(/Power Fitness/)).toBeInTheDocument());
    expect(screen.getByRole("button", { name: /join gym/i })).toBeEnabled();
  });

  it("allows join for legacy invites with no invite_email", async () => {
    memberInviteService.preview.mockResolvedValue({ ...pendingPreview, invite_email: "" });
    render(<MemberRedeem {...baseProps} userEmail="anyone@x.com" />);
    await waitFor(() => expect(screen.getByText(/Power Fitness/)).toBeInTheDocument());
    expect(screen.getByRole("button", { name: /join gym/i })).toBeEnabled();
  });

  it("disables Join for non-pending invitations", async () => {
    memberInviteService.preview.mockResolvedValue({ ...pendingPreview, status: "redeemed" });
    render(<MemberRedeem {...baseProps} />);
    await waitFor(() => expect(screen.getByText(/redeemed/)).toBeInTheDocument());
    expect(screen.getByRole("button", { name: /join gym/i })).toBeDisabled();
  });

  it("matches emails with surrounding whitespace", async () => {
    memberInviteService.preview.mockResolvedValue({ ...pendingPreview, invite_email: "  member@x.com  " });
    render(<MemberRedeem {...baseProps} userEmail="member@x.com" />);
    await waitFor(() => expect(screen.getByText(/Power Fitness/)).toBeInTheDocument());
    expect(screen.getByRole("button", { name: /join gym/i })).toBeEnabled();
  });

  it("disables Join and warns when the signed-in email is unverified", async () => {
    render(<MemberRedeem {...baseProps} userVerified={false} />);
    await waitFor(() => expect(screen.getByText(/not verified yet/)).toBeInTheDocument());
    expect(screen.getByRole("button", { name: /join gym/i })).toBeDisabled();
  });

  it("ignores stale preview responses after the token changes", async () => {
    let resolveFirst;
    memberInviteService.preview
      .mockImplementationOnce(() => new Promise((r) => { resolveFirst = r; }))
      .mockResolvedValueOnce({ ...pendingPreview, invite_email: "new@x.com", member_name: "New Member" });
    const { rerender } = render(<MemberRedeem {...baseProps} token="tok-a" />);
    rerender(<MemberRedeem {...baseProps} token="tok-b" />);
    await waitFor(() => expect(screen.getByText("New Member")).toBeInTheDocument());
    resolveFirst({ ...pendingPreview, member_name: "Stale Member" });
    await waitFor(() => expect(screen.queryByText("Stale Member")).not.toBeInTheDocument());
    expect(screen.getByRole("button", { name: /join gym/i })).toBeDisabled();
  });

  it("never auto-redeems — redeem only fires on submit", async () => {
    const user = userEvent.setup();
    api.mockResolvedValue({});
    render(<MemberRedeem {...baseProps} />);
    await waitFor(() => expect(memberInviteService.preview).toHaveBeenCalled());
    expect(api).not.toHaveBeenCalled();
    await user.click(screen.getByRole("button", { name: /join gym/i }));
    await waitFor(() => expect(api).toHaveBeenCalledWith("/api/member-invitations/redeem",
      expect.objectContaining({ method: "POST" })));
  });
});
