import { useEffect, useState } from "react";
import { X, Copy, Check, MailPlus, RefreshCw, Ban, AlertCircle } from "lucide-react";
import { Button, Card } from "../ui";
import { memberInviteService } from "../../lib/services";
import { buildInviteLink } from "../../lib/inviteLink";
import { inviteStatus, INVITE_STATUS_STYLES } from "../../lib/inviteStatus";

/**
 * Per-trainer invitation manager opened from a trainer card. Receives the
 * trainer's *current* invitation row (or null) resolved by the parent — it
 * never guesses across trainers. Tokens are only fetched through the
 * purpose-specific /link endpoint while the invite is pending.
 */
const TrainerInvitationModal = ({ trainer, invite, scope, onClose, onChanged }) => {
  const [token, setToken] = useState(null);
  const [linkState, setLinkState] = useState("idle"); // idle | loading | ready | unavailable | error
  const [busy, setBusy] = useState(null); // 'resend' | 'revoke' | 'issue'
  const [copied, setCopied] = useState(false);
  const [error, setError] = useState(null);
  const [notice, setNotice] = useState(null);

  const status = invite ? inviteStatus(invite).toLowerCase() : "none";
  const canFetchLink = invite && status === "pending" && invite.link_available;

  useEffect(() => {
    let cancelled = false;
    if (!canFetchLink) return undefined;
    setLinkState("loading");
    memberInviteService.link(scope, invite.id)
      .then((res) => {
        if (cancelled) return;
        setToken(res.token);
        setLinkState("ready");
      })
      .catch((err) => {
        if (cancelled) return;
        setLinkState(err?.status === 409 || err?.status === 410 ? "unavailable" : "error");
      });
    return () => { cancelled = true; };
  }, [canFetchLink, invite?.id, scope]);

  const inviteLink = token ? buildInviteLink(token) : null;

  const copyLink = async () => {
    if (!inviteLink) return;
    try {
      await navigator.clipboard.writeText(inviteLink);
      setCopied(true);
      setTimeout(() => setCopied(false), 2000);
    } catch {
      setError("Could not copy — select and copy the link manually.");
    }
  };

  const runAction = async (kind, fn, successMsg) => {
    setBusy(kind);
    setError(null);
    setNotice(null);
    try {
      const res = await fn();
      if (res?.token) {
        setToken(res.token);
        setLinkState("ready");
      }
      setNotice(successMsg);
      onChanged?.();
    } catch (err) {
      setError(err?.message || "Action failed");
      onChanged?.();
    } finally {
      setBusy(null);
    }
  };

  const handleResend = () => {
    if (!confirm(`Resend the invitation to ${trainer.email || "this trainer"}? The previous link will stop working.`)) return;
    runAction("resend",
      () => memberInviteService.resend(scope, invite.id),
      "Invitation resent with a fresh link.");
  };

  const handleRevoke = () => {
    if (!confirm("Revoke this invitation? The link will stop working immediately.")) return;
    runAction("revoke",
      () => memberInviteService.revoke(scope, invite.id),
      "Invitation revoked.");
  };

  const handleIssue = () => {
    if (!confirm(`Send a new trainer invitation to ${trainer.email || "this trainer"}?`)) return;
    runAction("issue",
      () => memberInviteService.createAccount(scope, {
        role: "trainer",
        trainer_id: trainer.id,
        email: trainer.email || undefined
      }),
      "Invitation sent.");
  };

  const statusLabel = invite ? inviteStatus(invite) : "None";

  return (
    <div className="fixed inset-0 bg-slate-900/40 backdrop-blur-sm flex items-center justify-center p-4 z-50 animate-in fade-in duration-300">
      <Card className="max-w-md w-full p-0 rounded-2xl border-0 shadow-2xl bg-white overflow-hidden animate-in zoom-in-95 duration-200">
        <div className="flex items-start justify-between p-6 pb-4 border-b border-slate-100">
          <div className="min-w-0">
            <h2 className="text-lg font-black text-slate-900 truncate">Trainer Invitation</h2>
            <p className="text-sm text-slate-500 truncate">{trainer.name}</p>
          </div>
          <button onClick={onClose} className="p-2 text-slate-400 hover:text-slate-900 transition-colors shrink-0" aria-label="Close">
            <X className="h-5 w-5" />
          </button>
        </div>

        <div className="p-6 space-y-4">
          <div className="flex items-center justify-between gap-3">
            <div className="min-w-0">
              <p className="text-[10px] font-bold text-slate-400 uppercase tracking-widest">Email</p>
              <p className="text-sm font-semibold text-slate-800 break-all">{trainer.email || "—"}</p>
            </div>
            <span className={`inline-flex items-center px-2.5 py-1 rounded-full text-[10px] font-black uppercase tracking-widest border ${INVITE_STATUS_STYLES[statusLabel] || "bg-slate-100 text-slate-600 border-slate-200"}`}>
              {statusLabel}
            </span>
          </div>

          {error && (
            <div className="flex items-start gap-2 rounded-xl bg-rose-50 border border-rose-100 px-3 py-2 text-xs font-semibold text-rose-700">
              <AlertCircle className="h-4 w-4 shrink-0 mt-0.5" />
              <span className="break-words">{error}</span>
            </div>
          )}
          {notice && (
            <div className="rounded-xl bg-emerald-50 border border-emerald-100 px-3 py-2 text-xs font-semibold text-emerald-700">
              {notice}
            </div>
          )}

          {!invite && (
            <p className="text-sm text-slate-500">No invitation found for this trainer.</p>
          )}

          {status === "pending" && (
            <div className="space-y-2">
              <p className="text-[10px] font-bold text-slate-400 uppercase tracking-widest">Invitation Link</p>
              {linkState === "loading" && <p className="text-xs text-slate-400">Loading link…</p>}
              {linkState === "unavailable" && (
                <p className="text-xs text-amber-600">Link unavailable for this invitation — resend to generate a new one.</p>
              )}
              {linkState === "error" && (
                <p className="text-xs text-rose-600">Could not load the invitation link.</p>
              )}
              {inviteLink && (
                <div className="flex items-center gap-2">
                  <input
                    readOnly
                    value={inviteLink}
                    onFocus={(e) => e.target.select()}
                    className="flex-1 min-w-0 p-2.5 bg-slate-50 border border-slate-100 rounded-xl text-[11px] font-mono text-slate-700 outline-none"
                  />
                  <Button variant="outline" className="rounded-xl h-10 px-3 text-xs shrink-0" icon={copied ? Check : Copy} onClick={copyLink}>
                    {copied ? "Copied" : "Copy"}
                  </Button>
                </div>
              )}
              {invite.expires_at && (
                <p className="text-[11px] text-slate-400">Expires {new Date(invite.expires_at).toLocaleString("en-IN")}</p>
              )}
            </div>
          )}

          {status === "redeemed" && (
            <p className="text-sm text-slate-600">
              This trainer has already created their account. The invitation link is no longer active.
            </p>
          )}
          {status === "expired" && (
            <p className="text-sm text-slate-600">This invitation has expired. Resend to issue a fresh link.</p>
          )}
          {status === "revoked" && (
            <p className="text-sm text-slate-600">This invitation was revoked. Issue a new invitation to re-enable access.</p>
          )}

          <div className="flex flex-wrap gap-2 pt-2">
            {(status === "pending" || status === "expired") && invite && (
              <Button variant="outline" className="rounded-xl h-10 px-4 text-xs" icon={RefreshCw} loading={busy === "resend"} onClick={handleResend}>
                Resend Invitation
              </Button>
            )}
            {status === "pending" && invite && (
              <Button variant="outline" className="rounded-xl h-10 px-4 text-xs text-rose-600 border-rose-200 hover:bg-rose-50" icon={Ban} loading={busy === "revoke"} onClick={handleRevoke}>
                Revoke
              </Button>
            )}
            {(!invite || status === "revoked") && trainer.email && (
              <Button variant="primary" className="rounded-xl h-10 px-4 text-xs bg-slate-900 border-0" icon={MailPlus} loading={busy === "issue"} onClick={handleIssue}>
                Send Invitation
              </Button>
            )}
            {!invite && !trainer.email && (
              <p className="text-xs text-slate-400">Add an email address to this trainer before sending an invitation.</p>
            )}
          </div>
        </div>
      </Card>
    </div>
  );
};

export default TrainerInvitationModal;
