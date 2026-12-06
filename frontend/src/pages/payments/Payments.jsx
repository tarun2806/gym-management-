import { useState, useEffect } from "react";
import { Plus, TrendingUp, DollarSign, Filter, Wallet, Download, History
 , Search, CreditCard, X, ShieldCheck, ChevronRight } from "lucide-react";
import { useOrganization } from "../../contexts/OrganizationContext";
import { paymentService, memberService } from "../../lib/services";
import { Button, Card, PageHeader, StatCard } from "../../components/ui";
const Payments = () => {
  const { currentOrganization, isLoading: orgLoading } = useOrganization();
  const orgId = currentOrganization?.id ?? null;
  const [payments, setPayments] = useState([]);
  const [members, setMembers] = useState([]);
  const [memberNames, setMemberNames] = useState({});
  const [loading, setLoading] = useState(true);
  const [showAddModal, setShowAddModal] = useState(false);
  const [searchTerm, setSearchTerm] = useState("");
  const [newPayment, setNewPayment] = useState({
    member_id: "",
    amount: "",
    type: "membership",
    status: "completed",
    payment_method: "cash",
    transaction_ref: ""
  });
  const [submitLoading, setSubmitLoading] = useState(false);
  const [paymentIdemKey, setPaymentIdemKey] = useState("");
  useEffect(() => {
    if (orgLoading) return;
    let cancelled = false;
    const load = async () => {
      const names = await fetchMembers();
      if (!cancelled) await fetchPayments(names);
    };
    void load();
    return () => {
      cancelled = true;
    };
  }, [orgLoading, orgId]);
  const fetchPayments = async (names) => {
    const lookup = names ?? memberNames;
    try {
      setLoading(true);
      const rows = await paymentService.list({ orgId });
      setPayments(rows.map((p) => ({
        ...p,
        member: p.member ?? (lookup[p.member_id] ? { name: lookup[p.member_id].name, membership_type: lookup[p.member_id].membership_type } : void 0)
      })));
    } catch (err) {
      console.error("Error fetching payments:", err);
    } finally {
      setLoading(false);
    }
  };
  const fetchMembers = async () => {
    try {
      const rows = await memberService.list({ orgId });
      setMembers(rows.filter((m) => m.status === "Active"));
      const names = {};
      rows.forEach((m) => {
        names[m.id] = { name: m.name, membership_type: m.membership_type };
      });
      setMemberNames(names);
      return names;
    } catch (err) {
      console.error("Error fetching members:", err);
      return {};
    }
  };
  const handleAddPayment = async (e) => {
    e.preventDefault();
    setSubmitLoading(true);
    try {
      const member = members.find((m) => m.id === newPayment.member_id);
      await paymentService.create({ orgId }, {
        member_id: newPayment.member_id,
        amount: parseFloat(newPayment.amount),
        type: newPayment.type,
        status: newPayment.status,
        payment_method: newPayment.payment_method,
        transaction_ref: newPayment.transaction_ref || undefined,
        idempotency_key: paymentIdemKey || undefined,
        member: member ? { name: member.name, membership_type: member.membership_type } : void 0
      });
      setShowAddModal(false);
      setNewPayment({ member_id: "", amount: "", type: "membership", status: "completed", payment_method: "cash", transaction_ref: "" });
      fetchPayments();
    } catch (err) {
      alert(`Failed to record payment: ${err.message}`);
    } finally {
      setSubmitLoading(false);
    }
  };
  const handleVerify = async (p) => {
    const ref = window.prompt("Transaction reference / UTR (optional):", p.transaction_ref || "");
    if (ref === null) return;
    try {
      await paymentService.verify({ orgId }, p.id, ref || undefined);
      fetchPayments();
    } catch (err) {
      alert(`Failed to verify payment: ${err.message}`);
    }
  };
  const handleCancel = async (p) => {
    if (!window.confirm(`Cancel this pending payment of ₹${Number(p.amount || 0).toLocaleString("en-IN")}? The record is kept for audit but can never be verified.`)) return;
    const reason = window.prompt("Cancellation reason (required):", "");
    if (reason === null) return;
    if (!reason.trim()) {
      alert("A cancellation reason is required.");
      return;
    }
    try {
      await paymentService.cancel({ orgId }, p.id, reason.trim());
      fetchPayments();
    } catch (err) {
      alert(`Failed to cancel payment: ${err.message}`);
    }
  };
  const filteredPayments = payments.filter(
    (p) => (p.member?.name ?? "").toLowerCase().includes(searchTerm.toLowerCase()) || (p.type || "").toLowerCase().includes(searchTerm.toLowerCase())
  );
  // Month-over-month growth derived from completed payments already loaded —
  // "—" when there is no prior-month baseline to compare against.
  const now = new Date();
  const monthStart = new Date(now.getFullYear(), now.getMonth(), 1);
  const prevStart = new Date(now.getFullYear(), now.getMonth() - 1, 1);
  const revIn = (from, to) => payments.reduce((acc, p) => {
    if (p.status !== "completed" || !p.created_at) return acc;
    const d = new Date(p.created_at);
    return d >= from && d < to ? acc + (Number(p.amount) || 0) : acc;
  }, 0);
  const revThisMonth = revIn(monthStart, now);
  const revLastMonth = revIn(prevStart, monthStart);
  const growthLabel = revLastMonth > 0
    ? `${revThisMonth >= revLastMonth ? "+" : ""}${(((revThisMonth - revLastMonth) / revLastMonth) * 100).toFixed(1)}%`
    : revThisMonth > 0 ? "New" : "—";
  const stats = [
    { label: "Revenue", val: `\u20B9${payments.reduce((acc, p) => acc + (p.status === "completed" ? Number(p.amount) || 0 : 0), 0).toLocaleString("en-IN")}`, icon: DollarSign, color: "text-emerald-600", bg: "bg-emerald-50" },
    { label: "Pending", val: `\u20B9${payments.reduce((acc, p) => acc + (p.status === "pending" ? Number(p.amount) || 0 : 0), 0).toLocaleString("en-IN")}`, icon: History, color: "text-amber-600", bg: "bg-amber-50" },
    { label: "Members", val: members.length, icon: Wallet, color: "text-indigo-600", bg: "bg-indigo-50" },
    { label: "Growth", val: growthLabel, icon: TrendingUp, color: "text-rose-600", bg: "bg-rose-50" }
  ];
  if (loading) {
    return <div className="h-[60vh] flex items-center justify-center">
        <ShieldCheck className="h-10 w-10 text-slate-900 animate-pulse" />
      </div>;
  }
  return <div className="space-y-10 pb-20 animate-in fade-in duration-500">
      <PageHeader
        title="Payments"
        subtitle="Track membership fees and transactions."
        actions={
          <>
            <Button variant="outline" className="rounded-xl px-6 h-12" icon={Download}>Export</Button>
            <Button variant="primary" className="rounded-xl px-6 h-12" icon={Plus} onClick={() => { setPaymentIdemKey(crypto.randomUUID()); setShowAddModal(true); }}>Record Payment</Button>
          </>
        }
      />

      <div className="grid grid-cols-1 gap-4 sm:grid-cols-2 xl:grid-cols-4">
        <StatCard label="Revenue" value={stats[0].val} icon={DollarSign} tone="emerald" />
        <StatCard label="Pending" value={stats[1].val} icon={History} tone="amber" />
        <StatCard label="Members" value={stats[2].val} icon={Wallet} tone="indigo" />
        <StatCard label="Growth" value={stats[3].val} icon={TrendingUp} tone="rose" />
      </div>

      <div className="flex flex-col md:flex-row gap-6 mt-12">
        <div className="relative group flex-1">
          <Search className="absolute left-4 top-1/2 -translate-y-1/2 h-4 w-4 text-slate-400 group-focus-within:text-indigo-500 transition-colors" />
          <input
    type="text"
    placeholder="Search by member name or payment type..."
    className="w-full pl-12 pr-6 py-3 bg-white border border-slate-100 rounded-xl focus:ring-4 focus:ring-indigo-50 outline-none font-bold text-xs shadow-sm transition-all text-slate-900"
    value={searchTerm}
    onChange={(e) => setSearchTerm(e.target.value)}
  />
        </div>
        <Button variant="outline" className="rounded-xl px-6 h-12" icon={Filter}>Filters</Button>
      </div>

      <Card className="rounded-3xl border-0 shadow-xl shadow-slate-200/40 bg-white overflow-hidden text-slate-900">
        <div className="overflow-x-auto">
          <table className="w-full text-left">
            <thead>
              <tr className="bg-slate-50 border-b border-slate-100/50">
                <th className="px-8 py-6 text-[10px] font-bold text-slate-400 uppercase tracking-widest">Member</th>
                <th className="px-8 py-6 text-[10px] font-bold text-slate-400 uppercase tracking-widest">Type</th>
                <th className="px-8 py-6 text-[10px] font-bold text-slate-400 uppercase tracking-widest text-center">Amount</th>
                <th className="px-8 py-6 text-[10px] font-bold text-slate-400 uppercase tracking-widest text-center">Status</th>
                <th className="px-8 py-6 text-[10px] font-bold text-slate-400 uppercase tracking-widest text-right">Date</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-50">
              {filteredPayments.map((p) => <tr key={p.id} className="group hover:bg-slate-50/50 transition-colors">
                  <td className="px-8 py-6">
                    <div className="flex items-center gap-4">
                      <div className="h-10 w-10 bg-slate-100 rounded-xl flex items-center justify-center text-slate-900 font-bold text-sm">
                        {(p.member?.name || "?")[0]}
                      </div>
                      <div>
                        <p className="font-bold text-slate-900 leading-tight">{p.member?.name}</p>
                        <p className="text-[9px] font-bold text-slate-400 uppercase tracking-widest">{p.member?.membership_type}</p>
                      </div>
                    </div>
                  </td>
                  <td className="px-8 py-6">
                    <div className="flex items-center gap-2">
                      <CreditCard className="h-3 w-3 text-slate-400" />
                      <span className="text-xs font-bold text-slate-600 capitalize">{p.type}</span>
                      {p.payment_method && <span className="text-[9px] font-bold text-slate-400 uppercase tracking-widest">· {p.payment_method.replace("_", " ")}</span>}
                    </div>
                  </td>
                  <td className="px-8 py-6 text-center">
                    <span className="text-sm font-bold text-slate-900">₹{Number(p.amount || 0).toLocaleString("en-IN")}</span>
                  </td>
                  <td className="px-8 py-6 text-center">
                    <span className={`px-4 py-1 rounded-full text-[9px] font-bold uppercase tracking-widest border ${p.status === "completed" ? "bg-emerald-50 text-emerald-600 border-emerald-100" : p.status === "cancelled" ? "bg-slate-100 text-slate-500 border-slate-200" : "bg-amber-50 text-amber-600 border-amber-100"}`}>
                      {p.status}
                    </span>
                  </td>
                  <td className="px-8 py-6 text-right">
                    <div className="flex items-center justify-end gap-2 group-hover:gap-3 transition-all">
                      {p.status === "pending" && <>
                        <button
                          onClick={() => handleVerify(p)}
                          className="rounded-lg bg-emerald-600 px-3 py-1.5 text-[10px] font-bold uppercase tracking-widest text-white hover:bg-emerald-700"
                        >Verify</button>
                        <button
                          onClick={() => handleCancel(p)}
                          className="rounded-lg bg-rose-50 px-3 py-1.5 text-[10px] font-bold uppercase tracking-widest text-rose-600 border border-rose-100 hover:bg-rose-100"
                        >Cancel</button>
                      </>}
                      <span className="text-[10px] font-bold text-slate-400 uppercase tracking-widest">
                        {p.created_at ? new Date(p.created_at).toLocaleDateString("en-IN") : "\u2014"}
                      </span>
                      <ChevronRight className="h-4 w-4 text-slate-300 group-hover:text-slate-500 transition-colors" />
                    </div>
                  </td>
                </tr>)}
            </tbody>
          </table>
        </div>
      </Card>

      {showAddModal && <div className="modal-overlay">
          <Card className="w-full max-w-lg bg-white rounded-3xl border-0 shadow-3xl p-10 relative">
            <button onClick={() => setShowAddModal(false)} className="absolute top-8 right-8 p-3 hover:bg-slate-100 rounded-2xl transition-colors">
              <X className="h-6 w-6 text-slate-400" />
            </button>
            <h3 className="text-2xl font-bold text-slate-900 mb-2 tracking-tight">Record Payment</h3>
            <p className="text-slate-500 font-medium mb-10 text-sm">Record a new payment transaction.</p>

            <form onSubmit={handleAddPayment} className="space-y-6">
              <div className="space-y-2">
                <label className="text-[10px] font-bold text-slate-400 uppercase tracking-widest ml-1">Member</label>
                <select
    className="w-full px-6 py-4 bg-slate-50 border border-slate-100 rounded-2xl outline-none font-bold text-sm focus:ring-4 focus:ring-indigo-50 transition-all appearance-none cursor-pointer text-slate-900"
    value={newPayment.member_id}
    onChange={(e) => setNewPayment({ ...newPayment, member_id: e.target.value })}
    required
  >
                  <option value="">Select Member</option>
                  {members.map((m) => <option key={m.id} value={m.id}>{m.name}</option>)}
                </select>
              </div>

              <div className="grid grid-cols-2 gap-6">
                <div className="space-y-2">
                  <label className="text-[10px] font-bold text-slate-400 uppercase tracking-widest ml-1">Amount (₹)</label>
                  <input
    type="number"
    className="w-full px-6 py-4 bg-slate-50 border border-slate-100 rounded-2xl outline-none font-bold text-sm focus:ring-4 focus:ring-indigo-50 transition-all text-slate-900"
    placeholder="2999"
    value={newPayment.amount}
    onChange={(e) => setNewPayment({ ...newPayment, amount: e.target.value })}
    required
  />
                </div>
                <div className="space-y-2">
                  <label className="text-[10px] font-bold text-slate-400 uppercase tracking-widest ml-1">Type</label>
                  <select
    className="w-full px-6 py-4 bg-slate-50 border border-slate-100 rounded-2xl outline-none font-bold text-sm focus:ring-4 focus:ring-indigo-50 transition-all appearance-none cursor-pointer text-slate-900"
    value={newPayment.type}
    onChange={(e) => setNewPayment({ ...newPayment, type: e.target.value })}
  >
                    <option value="membership">Membership</option>
                    <option value="trainer">Trainer Fee</option>
                    <option value="other">Other</option>
                  </select>
                </div>
              </div>

              <div className="grid grid-cols-2 gap-6">
                <div className="space-y-2">
                  <label className="text-[10px] font-bold text-slate-400 uppercase tracking-widest ml-1">Payment Method</label>
                  <select
    className="w-full px-6 py-4 bg-slate-50 border border-slate-100 rounded-2xl outline-none font-bold text-sm focus:ring-4 focus:ring-indigo-50 transition-all appearance-none cursor-pointer text-slate-900"
    value={newPayment.payment_method}
    onChange={(e) => setNewPayment({ ...newPayment, payment_method: e.target.value })}
  >
                    <option value="cash">Cash</option>
                    <option value="upi">UPI</option>
                    <option value="card">Card</option>
                    <option value="bank_transfer">Bank Transfer</option>
                    <option value="online">Online</option>
                    <option value="other">Other</option>
                  </select>
                </div>
                <div className="space-y-2">
                  <label className="text-[10px] font-bold text-slate-400 uppercase tracking-widest ml-1">Transaction Ref (optional)</label>
                  <input
    type="text"
    className="w-full px-6 py-4 bg-slate-50 border border-slate-100 rounded-2xl outline-none font-bold text-sm focus:ring-4 focus:ring-indigo-50 transition-all text-slate-900"
    placeholder="UTR / receipt no."
    value={newPayment.transaction_ref}
    onChange={(e) => setNewPayment({ ...newPayment, transaction_ref: e.target.value })}
  />
                </div>
              </div>

              <div className="space-y-2">
                <label className="text-[10px] font-bold text-slate-400 uppercase tracking-widest ml-1">Status</label>
                <div className="flex gap-4">
                  {["completed", "pending"].map((s) => <button
    key={s}
    type="button"
    onClick={() => setNewPayment({ ...newPayment, status: s })}
    className={`flex-1 py-4 rounded-2xl font-bold uppercase tracking-widest text-[9px] border transition-all ${newPayment.status === s ? "bg-slate-900 text-white border-slate-900 shadow-lg" : "bg-white text-slate-400 border-slate-100 hover:border-slate-200"}`}
  >
                      {s}
                    </button>)}
                </div>
              </div>

              <Button type="submit" variant="primary" className="w-full h-14 rounded-2xl font-bold uppercase tracking-widest text-[10px]" loading={submitLoading}>Save Payment</Button>
            </form>
          </Card>
        </div>}
    </div>;
};
var Payments_default = Payments;
export {
  Payments_default as default
};
