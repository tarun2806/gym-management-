import { Fragment, useState, useEffect } from "react";
import { UserPlus, Download  , Edit, Trash2, Eye, Phone, X, Mail, Shield, ShieldCheck, Filter, MailPlus, Copy, Check, Ban, History } from "lucide-react";
import { useOrganization } from "../../contexts/OrganizationContext";
import { memberService, memberInviteService, trainerService, planService } from "../../lib/services";
import { api } from "../../lib/api";
import { buildInviteLink } from "../../lib/inviteLink";
import { inviteStatus, inviteFilterCounts, filterInvitations } from "../../lib/inviteStatus";
import { accountStatus, statusLabel } from "../../lib/memberStatus";
import { Button, SearchInput, Card, PageHeader, StatCard } from "../../components/ui";
const Members = () => {
  const { currentOrganization, isLoading: orgLoading } = useOrganization();
  const orgId = currentOrganization?.id ?? null;
  const [searchTerm, setSearchTerm] = useState("");
  const [selectedFilter, setSelectedFilter] = useState("all");
  const [members, setMembers] = useState([]);
  const [trainers, setTrainers] = useState([]);
  const [loading, setLoading] = useState(true);
  const [showAddModal, setShowAddModal] = useState(false);
  const [showEditModal, setShowEditModal] = useState(false);
  const [showViewModal, setShowViewModal] = useState(false);
  const [selectedMember, setSelectedMember] = useState(null);
  const [memberSubs, setMemberSubs] = useState([]);
  const [subsLoading, setSubsLoading] = useState(false);
  const [memberPlans, setMemberPlans] = useState([]);
  const [payPlanId, setPayPlanId] = useState("");
  const [payMethod, setPayMethod] = useState("cash");
  const [payBusy, setPayBusy] = useState(false);
  const [payMsg, setPayMsg] = useState(null);
  // Stable per (member, plan) attempt key — retries collapse server-side.
  const [payNonce, setPayNonce] = useState(() => crypto.randomUUID());
  const [newMember, setNewMember] = useState({
    name: "",
    email: "",
    phone: "",
    membership_type: "Basic",
    status: "Active",
    trainer_id: ""
  });
  const [submitLoading, setSubmitLoading] = useState(false);
  const [invitations, setInvitations] = useState([]);
  const [inviteFilter, setInviteFilter] = useState("pending");
  const [expandedInviteId, setExpandedInviteId] = useState(null);
  const [invitationsLoading, setInvitationsLoading] = useState(false);
  const [inviteBusyId, setInviteBusyId] = useState(null);
  const [issuedInvite, setIssuedInvite] = useState(null);
  const [copied, setCopied] = useState(false);
  const [notice, setNotice] = useState(null);
  const [inviteError, setInviteError] = useState(null);
  useEffect(() => {
    if (!orgLoading) { fetchMembers(); fetchInvitations(); fetchTrainers(); }
  }, [orgLoading, orgId]);
  const fetchTrainers = async () => {
    try {
      setTrainers(await trainerService.list({ orgId }));
    } catch (error) {
      console.error("Error fetching trainers:", error);
    }
  };
  const trainerName = (id) => {
    if (!id) return "Unassigned";
    return trainers.find((t) => t.id === id)?.name || "Assigned";
  };
  const fetchInvitations = async () => {
    try {
      setInvitationsLoading(true);
      setInvitations(await memberInviteService.list({ orgId }, { group: "current", role: "member" }));
    } catch (error) {
      console.error("Error fetching invitations:", error);
    } finally {
      setInvitationsLoading(false);
    }
  };
  const handleInvite = async (member) => {
    setInviteBusyId(member.id);
    setInviteError(null);
    setNotice(null);
    try {
      const res = await memberInviteService.create({ orgId }, member.id);
      setIssuedInvite({ ...res, memberName: member.name });
      setCopied(false);
      fetchInvitations();
    } catch (error) {
      setInviteError(error.message || "Failed to create invitation");
      if (error.status === 409) fetchMembers();
    } finally {
      setInviteBusyId(null);
    }
  };
  const handleRevokeInvite = async (inv) => {
    if (!confirm("Revoke this invitation? The member will no longer be able to use it.")) return;
    setInviteBusyId(inv.id);
    setInviteError(null);
    setNotice(null);
    try {
      await memberInviteService.revoke({ orgId }, inv.id);
      setNotice("Invitation revoked.");
      fetchInvitations();
    } catch (error) {
      setInviteError(error.message || "Failed to revoke invitation");
    } finally {
      setInviteBusyId(null);
    }
  };
  const copyToken = async () => {
    try {
      await navigator.clipboard.writeText(buildInviteLink(issuedInvite.token));
      setCopied(true);
    } catch {
      setInviteError("Could not copy — select and copy the token manually.");
    }
  };
  const handleCopyInviteLink = async (inv) => {
    setInviteBusyId(inv.id);
    setInviteError(null);
    try {
      const res = await memberInviteService.link({ orgId }, inv.id);
      await navigator.clipboard.writeText(buildInviteLink(res.token));
      setNotice("Invitation link copied.");
    } catch (error) {
      setInviteError(error.message || "Could not retrieve the invitation link.");
    } finally {
      setInviteBusyId(null);
    }
  };
  const handleResendInvite = async (inv) => {
    const memberName = members.find((m) => m.id === inv.member_id)?.name || "member";
    setInviteBusyId(inv.id);
    setInviteError(null);
    try {
      const res = await memberInviteService.resend({ orgId }, inv.id);
      setIssuedInvite({ ...res, memberName });
      setCopied(false);
      setNotice("Invitation resent with a fresh link.");
      fetchInvitations();
    } catch (error) {
      setInviteError(error.message || "Failed to resend invitation");
    } finally {
      setInviteBusyId(null);
    }
  };
  const handleReinviteAccount = async (inv) => {
    setInviteBusyId(inv.id);
    setInviteError(null);
    try {
      const res = await memberInviteService.createAccount({ orgId }, {
        role: inv.invite_role,
        email: inv.invite_email || undefined,
        branch_id: inv.branch_id || undefined
      });
      setIssuedInvite({ ...res, memberName: inv.invite_email || inv.invite_role });
      setCopied(false);
      setNotice("New invitation issued.");
      fetchInvitations();
    } catch (error) {
      setInviteError(error.message || "Failed to re-invite");
    } finally {
      setInviteBusyId(null);
    }
  };
  const handleSendNewInvite = (inv) => {
    if (inv.member_id) {
      const member = members.find((m) => m.id === inv.member_id)
        || { id: inv.member_id, name: inv.member_id };
      handleInvite(member);
    } else {
      handleReinviteAccount(inv);
    }
  };
  const fetchMembers = async () => {
    try {
      setLoading(true);
      const rows = await memberService.list({ orgId });
      rows.sort((a, b) => (b.join_date || "").localeCompare(a.join_date || ""));
      setMembers(rows);
    } catch (error) {
      console.error("Error fetching members:", error);
    } finally {
      setLoading(false);
    }
  };
  const handleAddMember = async (e) => {
    e.preventDefault();
    setSubmitLoading(true);
    try {
      await memberService.create({ orgId }, {
        name: newMember.name,
        email: newMember.email,
        phone: newMember.phone,
        membership_type: newMember.membership_type,
        status: newMember.status,
        trainer_id: newMember.trainer_id || null,
        send_invite: Boolean(newMember.email && newMember.email.trim())
      });
      setShowAddModal(false);
      setNewMember({
        name: "",
        email: "",
        phone: "",
        membership_type: "Basic",
        status: "Active",
        trainer_id: ""
      });
      fetchMembers();
    } catch (error) {
      const err = error;
      console.error("Error adding member:", err);
      alert(`Failed to add member: ${err.message || "Please try again."}`);
    } finally {
      setSubmitLoading(false);
    }
  };
  const handleUpdateMember = async (e) => {
    e.preventDefault();
    if (!selectedMember) return;
    setSubmitLoading(true);
    try {
      await memberService.update({ orgId }, selectedMember.id, {
        name: selectedMember.name,
        email: selectedMember.email,
        phone: selectedMember.phone,
        membership_type: selectedMember.membership_type,
        status: selectedMember.status,
        trainer_id: selectedMember.trainer_id || null
      });
      setShowEditModal(false);
      fetchMembers();
    } catch (error) {
      const err = error;
      console.error("Error updating member:", err);
      alert(`Failed to update member: ${err.message || "Error occurred"}`);
    } finally {
      setSubmitLoading(false);
    }
  };
  const handleDeleteMember = async (id) => {
    if (!confirm("Are you sure you want to delete this member?")) return;
    try {
      await memberService.remove({ orgId }, id);
      fetchMembers();
    } catch (error) {
      const err = error;
      console.error("Error deleting member:", err);
      alert(`Failed to delete member: ${err.message || "Error occurred"}`);
    }
  };
  const openEditModal = (member) => {
    setSelectedMember({ ...member });
    setShowEditModal(true);
  };
  const openViewModal = (member) => {
    setSelectedMember(member);
    setShowViewModal(true);
    setSubsLoading(true);
    setMemberSubs([]);
    api(`/api/members/subscriptions?member_id=${member.id}`, { scope: { orgId } })
      .then(setMemberSubs)
      .catch(() => setMemberSubs([]))
      .finally(() => setSubsLoading(false));
    if (memberPlans.length === 0) {
      planService.list({ orgId }).then(setMemberPlans).catch(() => {});
    }
    setPayMsg(null);
  };

  const handleSuspend = async (member) => {
    const reason = window.prompt("Suspension reason (shown to the member):", "");
    if (reason === null) return;
    try {
      await memberService.suspend({ orgId }, member.id, reason || undefined);
      fetchMembers();
    } catch (e) {
      setInviteError(e.message || "Failed to suspend member");
    }
  };

  const handleReactivate = async (member) => {
    try {
      await memberService.reactivate({ orgId }, member.id);
      fetchMembers();
    } catch (e) {
      setInviteError(e.message || "Failed to reactivate member");
    }
  };

  const handleRecordPayment = async () => {
    if (!payPlanId) { setPayMsg({ ok: false, text: "Select a membership plan." }); return; }
    setPayBusy(true); setPayMsg(null);
    try {
      const res = await memberService.subscribe({ orgId }, selectedMember.id, {
        plan_id: payPlanId, payment_method: payMethod,
        idempotency_key: `${selectedMember.id}:${payPlanId}:${payNonce}`
      });
      const activated = res?.activated;
      setPayMsg({ ok: true, text: activated
        ? "Payment recorded — membership activated."
        : "Payment recorded as pending — verify it under Payments to activate." });
      setPayPlanId("");
      setPayNonce(crypto.randomUUID());
      openViewModal(selectedMember);
      fetchMembers();
    } catch (e) {
      setPayMsg({ ok: false, text: e.message || "Failed to record payment" });
    } finally {
      setPayBusy(false);
    }
  };
  const filteredMembers = members.filter((member) => {
    const matchesSearch = member.name.toLowerCase().includes(searchTerm.toLowerCase()) || member.email && member.email.toLowerCase().includes(searchTerm.toLowerCase());
    const matchesFilter = selectedFilter === "all" || accountStatus(member).toLowerCase() === selectedFilter;
    return matchesSearch && matchesFilter;
  });
  // The API is queried with group=current, so `invitations` already holds one
  // current row per member/account; each row carries `history` (older attempts).
  const memberById = new Map(members.map((m) => [m.id, m]));
  const inviteDisplayName = (inv) => memberById.get(inv.member_id)?.name
    || inv.invite_email || inv.member_id || inv.invite_role || "Invitation";
  const inviteMatchesSearch = (inv) => {
    if (!searchTerm.trim()) return true;
    const q = searchTerm.trim().toLowerCase();
    const m = inv.member_id ? memberById.get(inv.member_id) : null;
    return [inviteDisplayName(inv), m?.email, inv.invite_email, inv.invite_role]
      .filter(Boolean).some((v) => String(v).toLowerCase().includes(q));
  };
  const visibleInvitations = filterInvitations(invitations, inviteFilter).filter(inviteMatchesSearch);
  const inviteStatusClass = {
    Pending: "bg-amber-100 text-amber-700",
    Redeemed: "bg-emerald-100 text-emerald-700",
    Revoked: "bg-red-100 text-red-700",
    Expired: "bg-orange-100 text-orange-700"
  };
  const inviteActionButton = "inline-flex items-center gap-1 px-2 py-1 rounded-lg text-[10px] font-bold border transition-colors disabled:opacity-40";
  const renderInviteActions = (inv) => {
    const status = inviteStatus(inv);
    const busy = inviteBusyId === inv.id || (inv.member_id && inviteBusyId === inv.member_id);
    const member = inv.member_id ? memberById.get(inv.member_id) : null;
    const historyBtn = <button
      onClick={() => setExpandedInviteId(expandedInviteId === inv.id ? null : inv.id)}
      disabled={busy}
      className={`${inviteActionButton} text-slate-600 hover:bg-slate-100 border-slate-200`}
      title="View invitation history"
    >
      <History className="h-3 w-3" /> History
    </button>;
    if (status === "Pending") return <div className="flex flex-wrap items-center justify-end gap-1">
      <button onClick={() => handleCopyInviteLink(inv)} disabled={busy} className={`${inviteActionButton} text-indigo-600 hover:bg-indigo-50 border-indigo-100`} title="Copy invitation link">
        <Copy className="h-3 w-3" /> Copy link
      </button>
      <button onClick={() => handleResendInvite(inv)} disabled={busy} className={`${inviteActionButton} text-slate-600 hover:bg-slate-100 border-slate-200`} title="Resend invitation (new link + extended expiry)">
        <Mail className="h-3 w-3" /> Resend
      </button>
      <button onClick={() => handleRevokeInvite(inv)} disabled={busy} className={`${inviteActionButton} text-red-600 hover:bg-red-50 border-red-100`} title="Revoke invitation">
        <Ban className="h-3 w-3" /> Revoke
      </button>
      {historyBtn}
    </div>;
    if (status === "Expired") return <div className="flex flex-wrap items-center justify-end gap-1">
      <button onClick={() => handleResendInvite(inv)} disabled={busy} className={`${inviteActionButton} text-slate-600 hover:bg-slate-100 border-slate-200`} title="Resend invitation (new link + extended expiry)">
        <Mail className="h-3 w-3" /> Resend
      </button>
      <button onClick={() => handleRevokeInvite(inv)} disabled={busy} className={`${inviteActionButton} text-red-600 hover:bg-red-50 border-red-100`} title="Revoke invitation">
        <Ban className="h-3 w-3" /> Revoke
      </button>
      {historyBtn}
    </div>;
    if (status === "Redeemed") return <div className="flex flex-wrap items-center justify-end gap-1">
      {member && <button onClick={() => openViewModal(member)} disabled={busy} className={`${inviteActionButton} text-brand-600 hover:bg-brand-50 border-brand-100`} title="View member profile">
        <Eye className="h-3 w-3" /> View member
      </button>}
      {historyBtn}
    </div>;
    if (status === "Revoked") return <div className="flex flex-wrap items-center justify-end gap-1">
      <button onClick={() => handleSendNewInvite(inv)} disabled={busy} className={`${inviteActionButton} text-brand-600 hover:bg-brand-50 border-brand-100`} title="Send a new invitation">
        <MailPlus className="h-3 w-3" /> Send new invitation
      </button>
      {historyBtn}
    </div>;
    return historyBtn;
  };
  const renderInviteHistory = (inv) => {
    const history = Array.isArray(inv.history) ? inv.history : [];
    if (history.length === 0) {
      return <p className="text-xs text-slate-400 font-bold py-2">No earlier invitation attempts.</p>;
    }
    return <div className="space-y-1.5">
      {history.map((h) => {
        const hs = inviteStatus(h);
        return <div key={h.id} className="flex flex-wrap items-center gap-x-4 gap-y-1 rounded-lg bg-slate-50 px-3 py-2 text-[11px]">
          <span className={`inline-flex px-2 py-0.5 rounded-full text-[9px] font-bold uppercase tracking-widest ${inviteStatusClass[hs] || "bg-slate-100 text-slate-500"}`}>{hs}</span>
          <span className="text-slate-500">Created {new Date(h.created_at).toLocaleDateString("en-IN")}</span>
          <span className="text-slate-500">Expires {new Date(h.expires_at).toLocaleDateString("en-IN")}</span>
          {h.redeemed_at && <span className="text-emerald-600 font-bold">Redeemed {new Date(h.redeemed_at).toLocaleDateString("en-IN")}</span>}
          {h.revoked_at && <span className="text-red-500 font-bold">Revoked {new Date(h.revoked_at).toLocaleDateString("en-IN")}</span>}
        </div>;
      })}
    </div>;
  };
  const getStatusColor = (status) => {
    switch (status?.toLowerCase()) {
      case "active":
        return "bg-emerald-50 text-emerald-700 ring-1 ring-emerald-200";
      case "inactive":
        return "bg-rose-50 text-rose-700 ring-1 ring-rose-200";
      case "suspended":
        return "bg-red-50 text-red-700 ring-1 ring-red-200";
      case "pending":
        return "bg-amber-100 text-amber-700 ring-1 ring-amber-200";
      default:
        return "bg-slate-100 text-slate-700 ring-1 ring-slate-200";
    }
  };
  const getMembershipStyle = (type) => {
    switch (type?.toLowerCase()) {
      case "premium":
        return "bg-indigo-50 text-indigo-700 border-indigo-100";
      case "vip":
        return "bg-amber-50 text-amber-700 border-amber-100";
      default:
        return "bg-slate-50 text-slate-700 border-slate-100";
    }
  };
  return <div className="space-y-6 pb-12 animate-in fade-in duration-500">
      {
    /* Header Block */
  }
      <PageHeader
        title="Members"
        subtitle="View and manage all members."
        actions={
          <>
            <Button variant="outline" className="rounded-xl px-4 h-10 text-sm" icon={Download}>
              Export
            </Button>
            <Button variant="primary" className="rounded-xl px-6 h-10 text-sm" icon={UserPlus} onClick={() => setShowAddModal(true)}>
              Add New
            </Button>
          </>
        }
      />

      {
    /* Stats Quick View */
  }
      <div className="grid grid-cols-2 gap-4 lg:grid-cols-4">
        <StatCard label="Total" value={members.length} tone="slate" />
        <StatCard label="Active" value={members.filter((m) => accountStatus(m) === "ACTIVE").length} tone="emerald" />
        <StatCard label="Suspended" value={members.filter((m) => accountStatus(m) === "SUSPENDED").length} tone="rose" />
        <StatCard label="Pending" value={members.filter((m) => accountStatus(m) === "PENDING").length} tone="amber" />
      </div>

      <SearchInput
    value={searchTerm}
    onChange={setSearchTerm}
    placeholder="Search members..."
    filters={[
      { value: "all", label: "All Status" },
      { value: "active", label: "Active" },
      { value: "suspended", label: "Suspended" },
      { value: "pending", label: "Pending" }
    ]}
    selectedFilter={selectedFilter}
    onFilterChange={setSelectedFilter}
    className="rounded-2xl border-slate-100 shadow-lg shadow-slate-200/30 py-2"
  />

      {notice && <div className="rounded-xl border border-emerald-200 bg-emerald-50 px-4 py-3 text-sm font-semibold text-emerald-700">{notice}</div>}
      {inviteError && <div className="rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-sm font-semibold text-red-700">{inviteError}</div>}

      {
    /* Invitations */
  }
      <Card className="rounded-2xl border-slate-100 shadow-xl shadow-slate-200/50 overflow-hidden bg-white">
        <div className="px-6 py-4 border-b border-slate-100 flex items-center justify-between">
          <div>
            <h2 className="text-sm font-bold text-slate-900 uppercase tracking-widest">Member Invitations</h2>
            <p className="text-xs text-slate-400 mt-0.5">Portal access links for members. Tokens are shown once at creation.</p>
          </div>
          <button onClick={fetchInvitations} className="text-xs font-bold text-brand-600 hover:text-brand-700">Refresh</button>
        </div>
        {!invitationsLoading && invitations.length > 0 && (() => {
          const counts = inviteFilterCounts(invitations);
          const filters = [["pending", "Pending"], ["redeemed", "Redeemed"], ["revoked", "Revoked"], ["expired", "Expired"], ["all", "All"]];
          return <div className="px-6 py-3 border-b border-slate-100 flex flex-wrap gap-2">
            {filters.map(([key, label]) => <button
              key={key}
              onClick={() => setInviteFilter(key)}
              className={`inline-flex items-center gap-1.5 px-3 py-1.5 rounded-full text-[11px] font-bold transition-colors ${inviteFilter === key ? "bg-brand-600 text-white" : "bg-slate-100 text-slate-500 hover:bg-slate-200"}`}
            >
              {label}<span className={`px-1.5 py-0.5 rounded-full text-[9px] font-bold ${inviteFilter === key ? "bg-white/20 text-white" : "bg-slate-200 text-slate-500"}`}>{counts[key]}</span>
            </button>)}
          </div>;
        })()}
        {invitationsLoading ? <div className="p-8 text-center text-sm text-slate-400">Loading invitations…</div> : invitations.length === 0 ? <div className="p-12 text-center">
          <div className="h-14 w-14 bg-slate-50 rounded-full flex items-center justify-center mx-auto mb-4">
            <MailPlus className="h-6 w-6 text-slate-300" />
          </div>
          <h3 className="text-lg font-bold text-slate-900">No invitations yet</h3>
          <p className="text-slate-500 mt-1 text-sm">Use the invite action on a member row to send a portal invitation.</p>
        </div> : visibleInvitations.length === 0 ? <div className="p-8 text-center text-sm text-slate-400">{searchTerm.trim() ? "No invitations match your search." : `No ${inviteFilter === "all" ? "" : inviteFilter} invitations.`}</div> : <div className="overflow-x-auto">
          <table className="w-full text-left">
            <thead>
              <tr className="bg-slate-50/50 border-b border-slate-100">
                <th className="px-6 py-3 text-[10px] font-bold text-slate-400 uppercase tracking-widest">Member</th>
                <th className="px-6 py-3 text-[10px] font-bold text-slate-400 uppercase tracking-widest">Status</th>
                <th className="px-6 py-3 text-[10px] font-bold text-slate-400 uppercase tracking-widest">Expires</th>
                <th className="px-6 py-3 text-[10px] font-bold text-slate-400 uppercase tracking-widest">Created</th>
                <th className="px-6 py-3 text-[10px] font-bold text-slate-400 uppercase tracking-widest text-right">Actions</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-50">
              {visibleInvitations.map((inv) => {
                const status = inviteStatus(inv);
                const member = inv.member_id ? memberById.get(inv.member_id) : null;
                const historyCount = Array.isArray(inv.history) ? inv.history.length : 0;
                return <Fragment key={inv.id}>
                  <tr className="hover:bg-slate-50/50">
                    <td className="px-6 py-3">
                      <p className="text-sm font-bold text-slate-900">{inviteDisplayName(inv)}</p>
                      <p className="text-[10px] text-slate-400 mt-0.5">
                        {member?.email || inv.invite_email || inv.member_id || ""}
                        {member?.status ? ` · Member: ${statusLabel(member)}` : ""}
                        {!inv.member_id && inv.invite_role && inv.invite_role !== "member" ? ` · ${inv.invite_role.replace("_", " ")}` : ""}
                        {historyCount > 0 ? ` · ${historyCount} prior ${historyCount === 1 ? "attempt" : "attempts"}` : ""}
                      </p>
                    </td>
                    <td className="px-6 py-3"><span className={`inline-flex px-2 py-1 rounded-full text-[9px] font-bold uppercase tracking-widest ${inviteStatusClass[status] || "bg-slate-100 text-slate-500"}`}>{status}</span></td>
                    <td className="px-6 py-3 text-xs text-slate-500">{new Date(inv.expires_at).toLocaleDateString("en-IN")}</td>
                    <td className="px-6 py-3 text-xs text-slate-500">{new Date(inv.created_at).toLocaleDateString("en-IN")}</td>
                    <td className="px-6 py-3 text-right">{renderInviteActions(inv)}</td>
                  </tr>
                  {expandedInviteId === inv.id && <tr className="bg-slate-50/40">
                    <td colSpan={5} className="px-6 py-3">
                      <p className="text-[10px] font-bold text-slate-400 uppercase tracking-widest mb-2">Invitation history</p>
                      {renderInviteHistory(inv)}
                    </td>
                  </tr>}
                </Fragment>;
              })}
            </tbody>
          </table>
        </div>}
      </Card>

      {
    /* Main Table */
  }
      <Card className="rounded-2xl border-slate-100 shadow-xl shadow-slate-200/50 overflow-hidden bg-white">
        {loading ? <div className="p-12 text-center">
            <div className="animate-spin h-8 w-8 border-4 border-brand-600 border-t-transparent rounded-full mx-auto mb-3" />
            <p className="text-slate-500 font-bold text-sm">Loading members...</p>
          </div> : filteredMembers.length === 0 ? <div className="p-12 text-center">
            <div className="h-14 w-14 bg-slate-50 rounded-full flex items-center justify-center mx-auto mb-4">
              <Filter className="h-6 w-6 text-slate-300" />
            </div>
            <h3 className="text-xl font-bold text-slate-900">No members found</h3>
            <p className="text-slate-500 mt-1 text-sm">Try adjusting your filters.</p>
          </div> : <div className="overflow-x-auto">
            <table className="w-full text-left">
              <thead>
                <tr className="bg-slate-50/50 border-b border-slate-100">
                  <th className="px-6 py-4 text-[10px] font-bold text-slate-400 uppercase tracking-widest">Member</th>
                  <th className="px-6 py-4 text-[10px] font-bold text-slate-400 uppercase tracking-widest">Plan</th>
                  <th className="px-6 py-4 text-[10px] font-bold text-slate-400 uppercase tracking-widest">Status</th>
                  <th className="px-6 py-4 text-[10px] font-bold text-slate-400 uppercase tracking-widest text-right">Actions</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-50">
                {filteredMembers.map((member) => <tr key={member.id} className="group hover:bg-slate-50/50 transition-all duration-300">
                    <td className="px-6 py-4">
                      <div className="flex items-center gap-3">
                        <div className="h-10 w-10 rounded-xl bg-gradient-to-tr from-brand-600 to-indigo-600 flex items-center justify-center text-white font-bold text-base shadow-md">
                          {member.name.split(" ").map((n) => n[0]).join("")}
                        </div>
                        <div>
                          <p className="text-sm font-bold text-slate-900">{member.name}</p>
                          <div className="flex items-center gap-2 mt-0.5">
                            <span className="flex items-center text-[10px] text-slate-400">
                              <Mail className="h-2.5 w-2.5 mr-1" /> {member.email}
                            </span>
                          </div>
                        </div>
                      </div>
                    </td>
                    <td className="px-6 py-4">
                      <div className={`inline-flex px-3 py-1 rounded-lg text-[10px] font-bold border ${getMembershipStyle(member.membership_type)}`}>
                        {member.membership_type}
                      </div>
                      <p className="text-[9px] text-slate-400 mt-1 font-bold italic">
                        Joined {member.join_date ? new Date(member.join_date).toLocaleDateString("en-IN") : "N/A"}
                      </p>
                    </td>
                    <td className="px-6 py-4">
                      <div className={`inline-flex items-center px-2 py-1 rounded-full text-[9px] font-bold uppercase tracking-widest ${getStatusColor(statusLabel(member))}`}>
                        <div className={`h-1 w-1 rounded-full mr-1.5 ${accountStatus(member) === "ACTIVE" ? "bg-emerald-500" : accountStatus(member) === "PENDING" ? "bg-amber-500" : "bg-red-500"}`} />
                        {statusLabel(member)}
                      </div>
                    </td>
                    <td className="px-6 py-4 text-right">
                      <div className="flex items-center justify-end gap-1.5 opacity-0 group-hover:opacity-100 transition-opacity">
                        {!member.user_id && <button
    className="p-2 bg-white text-slate-400 hover:text-indigo-600 rounded-lg shadow-sm border border-slate-100 hover:border-indigo-100 transition-all disabled:opacity-40"
    title="Invite to member portal"
    disabled={inviteBusyId === member.id}
    onClick={() => handleInvite(member)}
  >
                          <MailPlus className="h-4 w-4" />
                        </button>}
                        <button className="p-2 bg-white text-slate-400 hover:text-brand-600 rounded-lg shadow-sm border border-slate-100 hover:border-brand-100 transition-all" onClick={() => openViewModal(member)}>
                          <Eye className="h-4 w-4" />
                        </button>
                        <button className="p-2 bg-white text-slate-400 hover:text-emerald-600 rounded-lg shadow-sm border border-slate-100 hover:border-emerald-100 transition-all" onClick={() => openEditModal(member)}>
                          <Edit className="h-4 w-4" />
                        </button>
                        <button className="p-2 bg-white text-slate-400 hover:text-red-600 rounded-lg shadow-sm border border-slate-100 hover:border-red-100 transition-all" onClick={() => handleDeleteMember(member.id)}>
                          <Trash2 className="h-4 w-4" />
                        </button>
                      </div>
                    </td>
                  </tr>)}
              </tbody>
            </table>
          </div>}
      </Card>

      {
    /* Add Member Modal */
  }
      {showAddModal && <div className="modal-overlay">
          <Card className="max-w-lg w-full p-0 rounded-2xl border-0 shadow-2xl bg-white overflow-hidden animate-in zoom-in-95 duration-200">
            <div className="p-6 md:p-8">
              <div className="flex justify-between items-start mb-6">
                <div>
                  <h2 className="text-xl font-bold text-slate-900">Add Member</h2>
                  <p className="text-slate-500 mt-1 text-sm">Enter details to create a new member.</p>
                </div>
                <button onClick={() => setShowAddModal(false)} className="p-2 text-slate-400 hover:text-slate-900 transition-colors">
                  <X className="h-5 w-5" />
                </button>
              </div>

              <form onSubmit={handleAddMember} className="space-y-4">
                <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
                  <div className="space-y-1">
                    <label className="text-xs font-bold text-slate-700 ml-1">Full Name</label>
                    <input
    type="text"
    required
    className="w-full p-3 bg-slate-50 border border-slate-100 rounded-xl focus:ring-2 focus:ring-brand-50 outline-none text-sm transition-all"
    value={newMember.name}
    onChange={(e) => setNewMember({ ...newMember, name: e.target.value })}
  />
                  </div>
                  <div className="space-y-1">
                    <label className="text-xs font-bold text-slate-700 ml-1">Email</label>
                    <input
    type="email"
    className="w-full p-3 bg-slate-50 border border-slate-100 rounded-xl focus:ring-2 focus:ring-brand-50 outline-none text-sm transition-all"
    value={newMember.email}
    onChange={(e) => setNewMember({ ...newMember, email: e.target.value })}
  />
                  </div>
                  <div className="space-y-1">
                    <label className="text-xs font-bold text-slate-700 ml-1">Phone</label>
                    <input
    type="tel"
    className="w-full p-3 bg-slate-50 border border-slate-100 rounded-xl focus:ring-2 focus:ring-brand-50 outline-none text-sm transition-all"
    value={newMember.phone}
    onChange={(e) => setNewMember({ ...newMember, phone: e.target.value })}
  />
                  </div>
                  <div className="space-y-1">
                    <label className="text-xs font-bold text-slate-700 ml-1">Plan</label>
                    <select
    className="w-full p-3 bg-slate-50 border border-slate-100 rounded-xl focus:ring-2 focus:ring-brand-50 outline-none text-sm transition-all appearance-none"
    value={newMember.membership_type}
    onChange={(e) => setNewMember({ ...newMember, membership_type: e.target.value })}
  >
                      <option value="Basic">Basic</option>
                      <option value="Premium">Premium</option>
                      <option value="VIP">VIP</option>
                    </select>
                  </div>
                  <div className="space-y-1">
                    <label className="text-xs font-bold text-slate-700 ml-1">Trainer</label>
                    <select
    className="w-full p-3 bg-slate-50 border border-slate-100 rounded-xl focus:ring-2 focus:ring-brand-50 outline-none text-sm transition-all appearance-none"
    value={newMember.trainer_id || ""}
    onChange={(e) => setNewMember({ ...newMember, trainer_id: e.target.value })}
  >
                      <option value="">Unassigned</option>
                      {trainers.map((t) => <option key={t.id} value={t.id}>{t.name}</option>)}
                    </select>
                  </div>
                </div>

                <div className="pt-4 flex gap-3 border-t border-slate-50">
                  <Button type="button" variant="outline" className="flex-1 rounded-xl py-3 text-sm h-10" onClick={() => setShowAddModal(false)}>Cancel</Button>
                  <Button type="submit" variant="primary" className="flex-1 rounded-xl py-3 bg-slate-900 border-0 text-sm h-10" loading={submitLoading}>Add Member</Button>
                </div>
              </form>
            </div>
          </Card>
        </div>}

      {
    /* Edit Member Modal */
  }
      {showEditModal && selectedMember && <div className="modal-overlay">
          <Card className="max-w-lg w-full p-0 rounded-2xl border-0 shadow-2xl bg-white overflow-hidden animate-in zoom-in-95 duration-200">
            <div className="p-6 md:p-8">
              <div className="flex justify-between items-start mb-6">
                <div>
                  <h2 className="text-xl font-bold text-slate-900">Edit Member</h2>
                  <p className="text-slate-500 mt-1 text-sm">Update member details.</p>
                </div>
                <button onClick={() => setShowEditModal(false)} className="p-2 text-slate-400 hover:text-slate-900 transition-colors">
                  <X className="h-5 w-5" />
                </button>
              </div>

              <form onSubmit={handleUpdateMember} className="space-y-4">
                <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
                  <div className="space-y-1">
                    <label className="text-xs font-bold text-slate-700 ml-1">Full Name</label>
                    <input
    type="text"
    required
    className="w-full p-3 bg-slate-50 border border-slate-100 rounded-xl focus:ring-2 focus:ring-brand-50 outline-none text-sm transition-all"
    value={selectedMember.name}
    onChange={(e) => setSelectedMember({ ...selectedMember, name: e.target.value })}
  />
                  </div>
                  <div className="space-y-1">
                    <label className="text-xs font-bold text-slate-700 ml-1">Email</label>
                    <input
    type="email"
    className="w-full p-3 bg-slate-50 border border-slate-100 rounded-xl focus:ring-2 focus:ring-brand-50 outline-none text-sm transition-all"
    value={selectedMember.email}
    onChange={(e) => setSelectedMember({ ...selectedMember, email: e.target.value })}
  />
                  </div>
                  <div className="space-y-1">
                    <label className="text-xs font-bold text-slate-700 ml-1">Phone</label>
                    <input
    type="tel"
    className="w-full p-3 bg-slate-50 border border-slate-100 rounded-xl focus:ring-2 focus:ring-brand-50 outline-none text-sm transition-all"
    value={selectedMember.phone}
    onChange={(e) => setSelectedMember({ ...selectedMember, phone: e.target.value })}
  />
                  </div>
                  <div className="space-y-1">
                    <label className="text-xs font-bold text-slate-700 ml-1">Plan</label>
                    <select
    className="w-full p-3 bg-slate-50 border border-slate-100 rounded-xl focus:ring-2 focus:ring-brand-50 outline-none text-sm transition-all appearance-none"
    value={selectedMember.membership_type}
    onChange={(e) => setSelectedMember({ ...selectedMember, membership_type: e.target.value })}
  >
                      <option value="Basic">Basic</option>
                      <option value="Premium">Premium</option>
                      <option value="VIP">VIP</option>
                    </select>
                  </div>
                  <div className="space-y-1">
                    <label className="text-xs font-bold text-slate-700 ml-1">Status</label>
                    <select
    className="w-full p-3 bg-slate-50 border border-slate-100 rounded-xl focus:ring-2 focus:ring-brand-50 outline-none text-sm transition-all appearance-none"
    value={selectedMember.status}
    onChange={(e) => setSelectedMember({ ...selectedMember, status: e.target.value })}
  >
                      <option value="Active">Active</option>
                      <option value="Inactive">Inactive</option>
                      <option value="Pending">Pending</option>
                    </select>
                  </div>
                  <div className="space-y-1">
                    <label className="text-xs font-bold text-slate-700 ml-1">Trainer</label>
                    <select
    className="w-full p-3 bg-slate-50 border border-slate-100 rounded-xl focus:ring-2 focus:ring-brand-50 outline-none text-sm transition-all appearance-none"
    value={selectedMember.trainer_id || ""}
    onChange={(e) => setSelectedMember({ ...selectedMember, trainer_id: e.target.value })}
  >
                      <option value="">Unassigned</option>
                      {trainers.map((t) => <option key={t.id} value={t.id}>{t.name}</option>)}
                    </select>
                  </div>
                </div>

                <div className="pt-4 flex gap-3 border-t border-slate-50">
                  <Button type="button" variant="outline" className="flex-1 rounded-xl py-3 text-sm h-10" onClick={() => setShowEditModal(false)}>Cancel</Button>
                  <Button type="submit" variant="primary" className="flex-1 rounded-xl py-3 bg-slate-900 border-0 text-sm h-10" loading={submitLoading}>Save Changes</Button>
                </div>
              </form>
            </div>
          </Card>
        </div>}

      {
    /* View Member Modal */
  }
      {showViewModal && selectedMember && <div className="modal-overlay">
          <Card className="max-w-xl w-full p-0 rounded-3xl border-0 shadow-2xl bg-white overflow-hidden animate-in slide-in-from-bottom-4 duration-400">
            <div className="relative h-32 bg-gradient-to-r from-brand-600 to-indigo-700">
              <button onClick={() => setShowViewModal(false)} className="absolute top-4 right-4 p-2 bg-white/20 text-white hover:bg-white/40 rounded-full backdrop-blur-md transition-colors">
                <X className="h-4 w-4" />
              </button>
              <div className="absolute -bottom-12 left-8 h-24 w-24 rounded-2xl bg-white p-1.5 shadow-xl">
                <div className="h-full w-full rounded-xl bg-gradient-to-tr from-brand-600 to-indigo-600 flex items-center justify-center text-white text-3xl font-bold">
                  {selectedMember.name[0]}
                </div>
              </div>
            </div>

            <div className="pt-14 px-8 pb-8">
              <div className="flex justify-between items-start">
                <div>
                  <h2 className="text-2xl font-bold text-slate-900">{selectedMember.name}</h2>
                  <p className="text-slate-500 font-bold mt-1 uppercase tracking-widest text-[10px]">{selectedMember.membership_type} Member</p>
                </div>
                <div className={`px-3 py-1 rounded-full text-[9px] font-bold uppercase tracking-widest ${getStatusColor(statusLabel(selectedMember))}`}>
                  {statusLabel(selectedMember)}
                </div>
              </div>

              <div className="grid grid-cols-2 gap-6 mt-8 border-t border-slate-50 pt-6">
                <div className="space-y-4">
                  <div className="flex items-center gap-3">
                    <div className="h-9 w-9 bg-slate-50 rounded-xl flex items-center justify-center text-slate-400">
                      <Mail className="h-4 w-4" />
                    </div>
                    <div>
                      <p className="text-[9px] font-bold text-slate-400 uppercase tracking-widest">Email</p>
                      <p className="text-xs font-bold text-slate-900">{selectedMember.email || "None"}</p>
                    </div>
                  </div>
                  <div className="flex items-center gap-3">
                    <div className="h-9 w-9 bg-slate-50 rounded-xl flex items-center justify-center text-slate-400">
                      <Phone className="h-4 w-4" />
                    </div>
                    <div>
                      <p className="text-[9px] font-bold text-slate-400 uppercase tracking-widest">Phone</p>
                      <p className="text-xs font-bold text-slate-900">{selectedMember.phone || "None"}</p>
                    </div>
                  </div>
                </div>
                <div className="space-y-4">
                  <div className="flex items-center gap-3">
                    <div className="h-9 w-9 bg-slate-50 rounded-xl flex items-center justify-center text-slate-400">
                      <ShieldCheck className="h-4 w-4" />
                    </div>
                    <div>
                      <p className="text-[9px] font-bold text-slate-400 uppercase tracking-widest">Trainer</p>
                      <p className="text-xs font-bold text-slate-900">{trainerName(selectedMember.trainer_id)}</p>
                    </div>
                  </div>
                  <div className="flex items-center gap-3">
                    <div className="h-9 w-9 bg-slate-50 rounded-xl flex items-center justify-center text-slate-400">
                      <Shield className="h-4 w-4" />
                    </div>
                    <div>
                      <p className="text-[9px] font-bold text-slate-400 uppercase tracking-widest">Joined</p>
                      <p className="text-xs font-bold text-slate-900">{selectedMember.join_date ? new Date(selectedMember.join_date).toLocaleDateString("en-IN") : "N/A"}</p>
                    </div>
                  </div>
                </div>
              </div>

              <div className="mt-8 pt-6 border-t border-slate-50">
                <p className="text-[10px] font-bold text-slate-400 uppercase tracking-widest mb-3">Subscription History</p>
                {subsLoading ? <p className="text-xs text-slate-400 font-bold">Loading…</p>
                  : memberSubs.length === 0 ? <p className="text-xs text-slate-400 font-bold">No subscription records yet.</p>
                  : <div className="space-y-2 max-h-48 overflow-y-auto">
                    {memberSubs.map((s) => <div key={s.id} className="flex items-center justify-between rounded-xl bg-slate-50 px-4 py-3">
                      <div>
                        <p className="text-xs font-bold text-slate-900">{s.plan_name || s.plan_id || "Plan"}</p>
                        <p className="text-[10px] font-bold text-slate-400">
                          {s.start_date ? new Date(s.start_date).toLocaleDateString("en-IN") : "—"} → {s.end_date ? new Date(s.end_date).toLocaleDateString("en-IN") : "—"}
                        </p>
                      </div>
                      <div className="text-right">
                        <p className="text-xs font-bold text-slate-900">{s.currency || "INR"} {s.price != null ? Number(s.price).toLocaleString("en-IN") : "—"}</p>
                        <span className={`inline-block mt-0.5 px-2 py-0.5 rounded-full text-[8px] font-bold uppercase tracking-widest ${s.status === "active" ? "bg-emerald-100 text-emerald-700" : s.status === "cancelled" ? "bg-red-100 text-red-600" : "bg-slate-200 text-slate-500"}`}>{s.status}</span>
                      </div>
                    </div>)}
                  </div>}
              </div>

              <div className="mt-8 pt-6 border-t border-slate-50">
                <p className="text-[10px] font-bold text-slate-400 uppercase tracking-widest mb-3">Record Membership Payment</p>
                <div className="flex flex-wrap items-center gap-2">
                  <select value={payPlanId} onChange={(e) => setPayPlanId(e.target.value)} className="h-10 flex-1 min-w-[160px] rounded-xl border border-slate-200 bg-white px-3 text-sm font-semibold text-slate-700">
                    <option value="">Select plan…</option>
                    {memberPlans.map((p) => <option key={p.id} value={p.id}>{p.name} — ₹{p.payablePrice ?? p.price ?? p.discount_price ?? ""}</option>)}
                  </select>
                  <select value={payMethod} onChange={(e) => setPayMethod(e.target.value)} className="h-10 rounded-xl border border-slate-200 bg-white px-3 text-sm font-semibold text-slate-700">
                    <option value="cash">Cash</option>
                    <option value="qr">QR</option>
                    <option value="upi">UPI</option>
                    <option value="other">Other</option>
                  </select>
                  <Button variant="primary" className="h-10 rounded-xl px-4 text-sm" disabled={payBusy || memberPlans.length === 0} onClick={handleRecordPayment}>
                    {payBusy ? "Recording…" : "Record"}
                  </Button>
                </div>
                {payMsg && <p className={`mt-2 text-xs font-bold ${payMsg.ok ? "text-emerald-600" : "text-red-600"}`}>{payMsg.text}</p>}
                <p className="mt-2 text-[10px] text-slate-400 font-semibold">Cash activates immediately. QR/UPI stays pending until verified under Payments.</p>
              </div>

              <div className="mt-6 pt-6 border-t border-slate-50 flex gap-3">
                {accountStatus(selectedMember) === "SUSPENDED" ? (
                  <Button variant="outline" className="flex-1 rounded-xl py-3 text-sm h-10" onClick={() => handleReactivate(selectedMember)}>Reactivate Account</Button>
                ) : (
                  <Button variant="outline" className="flex-1 rounded-xl py-3 text-sm h-10 text-amber-600 border-amber-200 hover:bg-amber-50" onClick={() => handleSuspend(selectedMember)}>Suspend Account</Button>
                )}
                <Button variant="outline" className="flex-1 rounded-xl py-3 text-sm h-10" onClick={() => setShowViewModal(false)}>Close</Button>
                <Button variant="primary" className="flex-1 rounded-xl py-3 bg-slate-900 border-0 text-sm h-10" onClick={() => {
    setShowViewModal(false);
    openEditModal(selectedMember);
  }}>Edit</Button>
              </div>
            </div>
          </Card>
        </div>}

      {
    /* Invitation Token Modal — raw token shown exactly once */
  }
      {issuedInvite && <div className="modal-overlay">
          <Card className="max-w-md w-full p-0 rounded-3xl border-0 shadow-2xl bg-white overflow-hidden animate-in zoom-in-95 duration-200">
            <div className="p-6 md:p-8">
              <div className="flex justify-between items-start mb-4">
                <div>
                  <h2 className="text-xl font-bold text-slate-900">Invitation Created</h2>
                  <p className="text-slate-500 mt-1 text-sm">Share this invitation with <span className="font-bold">{issuedInvite.memberName}</span>. It is shown only once.</p>
                  {issuedInvite.email_sent === false && <p className="mt-2 rounded-lg bg-amber-50 px-3 py-2 text-xs font-semibold text-amber-700">Email is not configured — share the link or token manually.</p>}
                </div>
                <button onClick={() => setIssuedInvite(null)} className="p-2 text-slate-400 hover:text-slate-900 transition-colors">
                  <X className="h-5 w-5" />
                </button>
              </div>
              <div className="rounded-xl bg-slate-50 border border-slate-200 p-4">
                <p className="text-[10px] font-bold text-slate-400 uppercase tracking-widest mb-2">Invitation link</p>
                <p className="text-xs font-mono text-slate-800 break-all select-all">{buildInviteLink(issuedInvite.token)}</p>
              </div>
              <p className="text-xs text-slate-500 mt-3">
                The member opens the link (or enters the token under <span className="font-bold">Join a Gym</span>) after signing in.
                Expires {new Date(issuedInvite.expires_at).toLocaleString("en-IN")}.
              </p>
              <div className="pt-4 flex gap-3">
                <Button variant="outline" className="flex-1 rounded-xl py-3 text-sm h-10" icon={copied ? Check : Copy} onClick={copyToken}>
                  {copied ? "Copied" : "Copy token"}
                </Button>
                <Button variant="primary" className="flex-1 rounded-xl py-3 bg-slate-900 border-0 text-sm h-10" onClick={() => setIssuedInvite(null)}>Done</Button>
              </div>
            </div>
          </Card>
        </div>}
    </div>;
};
var Members_default = Members;
export {
  Members_default as default
};
