import { useEffect, useMemo, useState } from "react";
import { useOrganization } from "../../contexts/OrganizationContext";
import { api } from "../../lib/api";
import { memberService, paymentService } from "../../lib/services";
import { Button, Card, PageHeader, StatCard } from "../../components/ui";

const FILTERS = [
  ["all", "All members"],
  ["reconciliation", "Reconciliation required"],
  ["pending", "Payment pending"],
  ["qr", "QR pending"],
  ["cash", "Cash pending"],
  ["verified", "Payment verified"],
  ["historical", "Historical verified"],
  ["expired", "Membership expired"],
  ["suspended", "Suspended"]
];

const match = (row, f) => {
  switch (f) {
    case "reconciliation": return row.classification === "PAYMENT_RECONCILIATION_REQUIRED";
    case "pending": return row.classification === "PAYMENT_PENDING";
    case "qr": return row.classification === "PAYMENT_PENDING" && ["qr", "upi"].includes(row.latest_payment_method);
    case "cash": return row.classification === "PAYMENT_PENDING" && row.latest_payment_method === "cash";
    case "verified": return row.classification === "PAYMENT_VERIFIED" && !row.has_historical;
    case "historical": return row.has_historical;
    case "expired": return row.classification === "MEMBERSHIP_EXPIRED";
    case "suspended": return row.account_status === "SUSPENDED";
    default: return true;
  }
};

const CLASS_STYLE = {
  PAYMENT_VERIFIED: "bg-emerald-50 text-emerald-700 border-emerald-100",
  PAYMENT_RECONCILIATION_REQUIRED: "bg-amber-50 text-amber-700 border-amber-100",
  PAYMENT_PENDING: "bg-blue-50 text-blue-700 border-blue-100",
  MEMBERSHIP_EXPIRED: "bg-red-50 text-red-600 border-red-100"
};

export default function Reconciliation() {
  const { currentOrganization, isLoading: orgLoading } = useOrganization();
  const orgId = currentOrganization?.id ?? null;
  const [rows, setRows] = useState([]);
  const [loading, setLoading] = useState(true);
  const [filter, setFilter] = useState("all");
  const [msg, setMsg] = useState(null);

  const load = async () => {
    if (!orgId) return;
    try {
      setLoading(true);
      setRows(await api("/api/members/reconciliation", { scope: { orgId } }));
    } catch (e) {
      setMsg({ ok: false, text: e.message || "Failed to load reconciliation" });
    } finally {
      setLoading(false);
    }
  };
  useEffect(() => { if (!orgLoading) load(); }, [orgLoading, orgId]);

  const filtered = useMemo(() => rows.filter((r) => match(r, filter)), [rows, filter]);
  const counts = useMemo(() => ({
    required: rows.filter((r) => r.classification === "PAYMENT_RECONCILIATION_REQUIRED").length,
    pending: rows.filter((r) => r.classification === "PAYMENT_PENDING").length,
    suspended: rows.filter((r) => r.account_status === "SUSPENDED").length
  }), [rows]);

  const confirmHistorical = async (row) => {
    const amount = window.prompt(`Historical amount paid by ${row.name} (₹):`, "");
    if (amount === null) return;
    const paidAt = window.prompt("Payment date (YYYY-MM-DD):", row.expiry_date || "");
    if (paidAt === null) return;
    const ref = window.prompt("Receipt / reference (optional):", "") || "";
    try {
      await api(`/api/members/${row.member_id}/historical-payment`, {
        method: "POST", scope: { orgId },
        body: { amount, paid_at: paidAt, payment_method: "other", transaction_ref: ref || undefined, notes: "Historical payment confirmed by owner" }
      });
      setMsg({ ok: true, text: `Historical payment recorded for ${row.name}.` });
      load();
    } catch (e) {
      setMsg({ ok: false, text: e.message || "Failed to record historical payment" });
    }
  };

  const verifyPending = async (row) => {
    if (!row.pending_payment_id) return;
    const ref = window.prompt("Transaction reference / UTR (optional):", "");
    if (ref === null) return;
    try {
      await paymentService.verify({ orgId }, row.pending_payment_id, ref || undefined);
      setMsg({ ok: true, text: `Payment verified — ${row.name}'s membership is active.` });
      load();
    } catch (e) {
      setMsg({ ok: false, text: e.message || "Verification failed" });
    }
  };

  const toggleSuspend = async (row) => {
    try {
      if (row.account_status === "SUSPENDED") {
        await memberService.reactivate({ orgId }, row.member_id);
        setMsg({ ok: true, text: `${row.name} reactivated.` });
      } else {
        const reason = window.prompt(`Suspend ${row.name}? Reason (optional):`, "Payment reconciliation");
        if (reason === null) return;
        await memberService.suspend({ orgId }, row.member_id, reason || undefined);
        setMsg({ ok: true, text: `${row.name} suspended — gym access restricted, billing portal open.` });
      }
      load();
    } catch (e) {
      setMsg({ ok: false, text: e.message || "Action failed" });
    }
  };

  return (
    <div className="space-y-6 pb-12 animate-in fade-in duration-500">
      <PageHeader title="Payment Reconciliation" subtitle="Review legacy members, confirm historical payments and verify pending collections." />

      <div className="grid grid-cols-1 gap-4 sm:grid-cols-3">
        <StatCard label="Reconciliation required" value={counts.required} tone="amber" />
        <StatCard label="Payments pending" value={counts.pending} tone="blue" />
        <StatCard label="Suspended accounts" value={counts.suspended} tone="red" />
      </div>

      {msg && <div className={`rounded-lg p-3 text-sm font-semibold ${msg.ok ? "bg-emerald-50 text-emerald-700" : "bg-red-50 text-red-700"}`}>{msg.text}</div>}

      <div className="flex flex-wrap gap-2">
        {FILTERS.map(([key, label]) => (
          <button key={key} onClick={() => setFilter(key)}
            className={`rounded-full px-4 py-1.5 text-xs font-bold transition-colors ${filter === key ? "bg-slate-900 text-white" : "bg-white text-slate-500 border border-slate-200 hover:border-slate-300"}`}>
            {label}
          </button>
        ))}
      </div>

      <Card className="overflow-hidden">
        {loading ? <p className="p-8 text-center text-sm text-slate-400">Loading…</p> : filtered.length === 0 ? (
          <p className="p-8 text-center text-sm text-slate-400">No members in this view.</p>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full text-sm">
              <thead>
                <tr className="border-b border-slate-100 text-left text-[10px] font-bold uppercase tracking-widest text-slate-400">
                  <th className="px-6 py-3">Member</th>
                  <th className="px-6 py-3">Contact</th>
                  <th className="px-6 py-3">Membership</th>
                  <th className="px-6 py-3">Expiry</th>
                  <th className="px-6 py-3">Payment</th>
                  <th className="px-6 py-3">Account</th>
                  <th className="px-6 py-3 text-right">Actions</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-50">
                {filtered.map((r) => (
                  <tr key={r.member_id} className="hover:bg-slate-50/60">
                    <td className="px-6 py-3 font-bold text-slate-900">{r.name}</td>
                    <td className="px-6 py-3 text-xs text-slate-500">{[r.email, r.phone].filter(Boolean).join(" · ") || "—"}</td>
                    <td className="px-6 py-3 text-xs font-semibold text-slate-600">{r.plan_name || r.membership_type || "—"}</td>
                    <td className="px-6 py-3 text-xs text-slate-500">{r.expiry_date || "—"}</td>
                    <td className="px-6 py-3">
                      <span className={`inline-block rounded-full border px-2 py-0.5 text-[9px] font-bold uppercase tracking-widest ${CLASS_STYLE[r.classification] || "bg-slate-50 text-slate-500 border-slate-200"}`}>
                        {r.classification?.replace(/_/g, " ")}
                      </span>
                      {r.latest_payment_amount != null && <p className="mt-1 text-[10px] text-slate-400">₹{Number(r.latest_payment_amount).toLocaleString("en-IN")} {r.latest_payment_method}</p>}
                    </td>
                    <td className="px-6 py-3">
                      <span className={`inline-block rounded-full px-2 py-0.5 text-[9px] font-bold uppercase tracking-widest ${r.account_status === "SUSPENDED" ? "bg-red-50 text-red-600" : "bg-emerald-50 text-emerald-700"}`}>
                        {r.account_status === "SUSPENDED" ? "Suspended" : r.member_status}
                      </span>
                    </td>
                    <td className="px-6 py-3">
                      <div className="flex flex-wrap justify-end gap-1.5">
                        {r.classification === "PAYMENT_PENDING" && r.pending_payment_id && (
                          <Button variant="primary" className="h-8 rounded-lg px-3 text-[10px]" onClick={() => verifyPending(r)}>Verify</Button>
                        )}
                        {(r.classification === "PAYMENT_RECONCILIATION_REQUIRED" || r.classification === "MEMBERSHIP_EXPIRED") && (
                          <Button variant="outline" className="h-8 rounded-lg px-3 text-[10px]" onClick={() => confirmHistorical(r)}>Historical paid</Button>
                        )}
                        <Button variant="outline" className={`h-8 rounded-lg px-3 text-[10px] ${r.account_status === "SUSPENDED" ? "text-emerald-600 border-emerald-200" : "text-amber-600 border-amber-200"}`} onClick={() => toggleSuspend(r)}>
                          {r.account_status === "SUSPENDED" ? "Reactivate" : "Suspend"}
                        </Button>
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </Card>
      <p className="text-xs text-slate-400">Historical confirmations record money received before GymPro tracking — they never count as new revenue and never alter membership dates. Suspended members keep login access to the restricted billing portal.</p>
    </div>
  );
}
