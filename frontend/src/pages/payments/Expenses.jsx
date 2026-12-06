import { useState, useEffect, useCallback, useMemo } from "react";
import { Plus, CheckCircle, Receipt, X, Banknote, Ban } from "lucide-react";
import { useToast } from "../../components/ui/Toast";
import { useOrganization } from "../../contexts/OrganizationContext";
import { useCurrency } from "../../lib/currency";
import { api } from "../../lib/api";
import { Button, Card, LoadError } from "../../components/ui";

const CATEGORIES = ["Rent", "Electricity", "Water", "Equipment", "Maintenance", "Marketing", "Internet", "Supplies", "Salaries", "Utilities", "Other"];
const EMPTY_FORM = {
  category: "Rent",
  description: "",
  amount: "",
  date: new Date().toISOString().slice(0, 10),
  due_date: "",
  payment_method: "",
  payment_reference: "",
  vendor: "",
  receipt_url: "",
  notes: "",
  recurring: false,
  recurrence_freq: "",
  mark_paid: false
};

const Expenses = () => {
  const { notify } = useToast();
  const { currentOrganization } = useOrganization();
  const cur = useCurrency();
  const [expenses, setExpenses] = useState([]);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState(null);
  const [showAddModal, setShowAddModal] = useState(false);
  const [editing, setEditing] = useState(null);
  const [form, setForm] = useState(EMPTY_FORM);
  const [filters, setFilters] = useState({ status: "", category: "", q: "" });
  const [payTarget, setPayTarget] = useState(null);
  const [payForm, setPayForm] = useState({ paid_date: new Date().toISOString().slice(0, 10), payment_method: "", payment_reference: "" });
  const [cancelTarget, setCancelTarget] = useState(null);
  const [cancelReason, setCancelReason] = useState("");
  const [submitLoading, setSubmitLoading] = useState(false);
  const money = (v) => cur.format(Number(v ?? 0));
  const orgId = currentOrganization?.id;
  const scope = useMemo(() => ({ orgId }), [orgId]);

  const fetchExpenses = useCallback(async () => {
    if (!orgId) return;
    try {
      setLoading(true);
      const params = new URLSearchParams();
      if (filters.status) params.set("status", filters.status);
      if (filters.category) params.set("category", filters.category);
      if (filters.q) params.set("q", filters.q);
      const qs = params.toString();
      const rows = await api(`/api/expenses${qs ? `?${qs}` : ""}`, { scope });
      setExpenses(rows.map((r) => ({ id: String(r.id), ...r })));
      setLoadError(null);
    } catch (err) {
      console.error("Error fetching expenses:", err);
      setLoadError(err?.message || "Failed to load expenses");
    } finally {
      setLoading(false);
    }
  }, [orgId, scope, filters.status, filters.category, filters.q]);

  useEffect(() => {
    if (orgId) fetchExpenses();
    else setLoading(false);
  }, [orgId, fetchExpenses]);

  const openCreate = () => { setForm(EMPTY_FORM); setEditing(null); setShowAddModal(true); };
  const openEdit = (e) => {
    setEditing(e);
    setForm({
      category: e.category || "Other",
      description: e.description || "",
      amount: String(e.amount ?? ""),
      date: e.date || "",
      due_date: e.due_date || "",
      payment_method: e.payment_method || "",
      vendor: e.vendor || "",
      receipt_url: e.receipt_url || "",
      notes: e.notes || "",
      recurring: !!e.recurring,
      recurrence_freq: e.recurrence_freq || "",
      mark_paid: false
    });
    setShowAddModal(true);
  };

  const handleSubmit = async (ev) => {
    ev.preventDefault();
    if (!currentOrganization) return;
    setSubmitLoading(true);
    const body = {
      category: form.category,
      description: form.description,
      amount: Number(form.amount),
      date: form.date,
      due_date: form.due_date || undefined,
      payment_method: form.payment_method || undefined,
      vendor: form.vendor || undefined,
      receipt_url: form.receipt_url || undefined,
      notes: form.notes || undefined,
      recurring: form.recurring,
      recurrence_freq: form.recurring ? form.recurrence_freq : undefined,
      mark_paid: form.mark_paid
    };
    try {
      if (editing) {
        await api(`/api/expenses/${editing.id}`, { method: "PATCH", scope, body });
        notify("Expense updated", "success");
      } else {
        await api("/api/expenses", { method: "POST", scope, body });
        notify("Expense recorded", "success");
      }
      setShowAddModal(false);
      fetchExpenses();
    } catch (err) {
      notify(`Failed: ${err.message}`, "error");
    } finally {
      setSubmitLoading(false);
    }
  };

  const act = async (fn, okMsg) => {
    try { await fn(); fetchExpenses(); notify(okMsg, "success"); }
    catch (err) { notify(`Failed: ${err.message}`, "error"); }
  };

  const setApproval = (expense, status) => act(() =>
    api(`/api/expenses/${expense.id}/status`, { method: "PATCH", scope, body: { status } }),
    `Expense ${status}`);

  const payExpense = () => act(async () => {
    await api(`/api/expenses/${payTarget.id}/pay`, {
      method: "POST", scope,
      body: { paid_date: payForm.paid_date, payment_method: payForm.payment_method || undefined, payment_reference: payForm.payment_reference || undefined }
    });
    setPayTarget(null);
  }, "Expense marked paid");

  const cancelExpense = () => act(async () => {
    await api(`/api/expenses/${cancelTarget.id}/cancel`, {
      method: "POST", scope, body: { reason: cancelReason }
    });
    setCancelTarget(null); setCancelReason("");
  }, "Expense cancelled");

  const badgeFor = (e) => {
    const ps = e.payment_status;
    const cls = {
      paid: "bg-emerald-50 text-emerald-700",
      overdue: "bg-rose-50 text-rose-700",
      cancelled: "bg-slate-100 text-slate-500",
      rejected: "bg-rose-50 text-rose-700",
      unpaid: "bg-amber-50 text-amber-700"
    }[ps] || "bg-amber-50 text-amber-700";
    return <span className={`px-2 py-1 rounded-full text-[9px] font-bold uppercase ${cls}`}>{ps}</span>;
  };

  const unpaidTotal = expenses.filter((e) => e.payment_status === "unpaid" || e.payment_status === "overdue")
    .reduce((a, e) => a + Number(e.amount || 0), 0);

  if (loading && expenses.length === 0) {
    return <div className="h-[60vh] flex items-center justify-center">
      <div className="animate-spin h-8 w-8 border-4 border-slate-900 border-t-transparent rounded-full" />
    </div>;
  }
  if (!currentOrganization) {
    return <div className="h-[60vh] flex items-center justify-center">
      <p className="text-slate-500 font-bold">Please select an organization first</p>
    </div>;
  }
  if (loadError) {
    return <div className="p-6"><LoadError description={loadError} onRetry={fetchExpenses} /></div>;
  }

  return <div className="space-y-6 pb-12 animate-in fade-in duration-500">
    <div className="flex justify-between items-center">
      <div>
        <h1 className="page-title">Expenses</h1>
        <p className="text-sm text-slate-500">Outstanding: <span className="font-bold text-amber-600">{money(unpaidTotal)}</span></p>
      </div>
      <Button variant="primary" icon={Plus} onClick={openCreate}>Add Expense</Button>
    </div>

    {/* Filters */}
    <Card className="p-3 rounded-xl border-0 shadow bg-white flex flex-wrap gap-2 items-center">
      <select value={filters.status} onChange={(e) => setFilters({ ...filters, status: e.target.value })} className="p-2 border rounded-lg text-sm">
        <option value="">All statuses</option>
        <option value="unpaid">Unpaid</option>
        <option value="overdue">Overdue</option>
        <option value="paid">Paid</option>
        <option value="cancelled">Cancelled</option>
        <option value="rejected">Rejected</option>
      </select>
      <select value={filters.category} onChange={(e) => setFilters({ ...filters, category: e.target.value })} className="p-2 border rounded-lg text-sm">
        <option value="">All categories</option>
        {CATEGORIES.map((c) => <option key={c} value={c}>{c}</option>)}
      </select>
      <input className="p-2 border rounded-lg text-sm flex-1 min-w-[160px]" placeholder="Search description or vendor…"
        value={filters.q} onChange={(e) => setFilters({ ...filters, q: e.target.value })} />
    </Card>

    <div className="space-y-3">
      {expenses.length === 0 && <Card className="p-8 text-center text-slate-400">
        No expenses found. Record your first expense to start tracking costs.
      </Card>}
      {expenses.map((expense) => <Card key={expense.id} className="rounded-xl border-0 shadow bg-white p-4">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div className="flex items-center gap-4">
            <Receipt className="h-8 w-8 text-slate-400" />
            <div>
              <p className="font-bold text-slate-900">{expense.category}{expense.recurring ? " ↻" : ""}</p>
              <p className="text-xs text-slate-500">{expense.description}{expense.vendor ? ` • ${expense.vendor}` : ""} • {expense.date}</p>
              {expense.due_date && expense.payment_status !== "paid" &&
                <p className="text-xs text-amber-600">Due {expense.due_date}</p>}
              {expense.cancel_reason && <p className="text-xs text-slate-400">Cancelled: {expense.cancel_reason}</p>}
            </div>
          </div>
          <div className="flex items-center gap-3">
            <span className="font-bold">{money(expense.amount)}</span>
            {badgeFor(expense)}
            {expense.status === "pending" && <Button variant="primary" size="sm" onClick={() => setApproval(expense, "approved")} icon={CheckCircle}>Approve</Button>}
            {expense.status === "approved" && expense.payment_status === "unpaid" && <>
              <Button variant="primary" size="sm" icon={Banknote} onClick={() => { setPayTarget(expense); setPayForm({ paid_date: new Date().toISOString().slice(0, 10), payment_method: expense.payment_method || "", payment_reference: "" }); }}>Pay</Button>
              <Button variant="secondary" size="sm" onClick={() => openEdit(expense)}>Edit</Button>
            </>}
            {(expense.payment_status === "unpaid" || expense.payment_status === "overdue") &&
              <Button variant="secondary" size="sm" icon={Ban} onClick={() => { setCancelTarget(expense); setCancelReason(""); }}>Cancel</Button>}
          </div>
        </div>
      </Card>)}
    </div>

    {/* Create/edit modal */}
    {showAddModal && <div className="modal-overlay">
      <Card className="max-w-lg w-full p-6 rounded-2xl bg-white max-h-[90vh] overflow-y-auto">
        <div className="flex justify-between items-center mb-4">
          <h2 className="text-xl font-bold">{editing ? "Edit Expense" : "Add Expense"}</h2>
          <button onClick={() => setShowAddModal(false)}><X className="h-5 w-5" /></button>
        </div>
        <form onSubmit={handleSubmit} className="space-y-4">
          <div className="grid grid-cols-2 gap-4">
            <div>
              <label className="text-xs font-bold text-slate-500 uppercase">Category *</label>
              <select className="w-full p-3 border rounded-xl mt-1" value={form.category}
                onChange={(e) => setForm({ ...form, category: e.target.value })}>
                {CATEGORIES.map((c) => <option key={c} value={c}>{c}</option>)}
              </select>
            </div>
            <div>
              <label className="text-xs font-bold text-slate-500 uppercase">Amount ({cur.code}) *</label>
              <input type="number" min="0.01" step="0.01" className="w-full p-3 border rounded-xl mt-1" value={form.amount}
                onChange={(e) => setForm({ ...form, amount: e.target.value })} required />
            </div>
          </div>
          <div>
            <label className="text-xs font-bold text-slate-500 uppercase">Description *</label>
            <input className="w-full p-3 border rounded-xl mt-1" value={form.description}
              onChange={(e) => setForm({ ...form, description: e.target.value })} required />
          </div>
          <div className="grid grid-cols-2 gap-4">
            <div>
              <label className="text-xs font-bold text-slate-500 uppercase">Expense Date *</label>
              <input type="date" className="w-full p-3 border rounded-xl mt-1" value={form.date}
                onChange={(e) => setForm({ ...form, date: e.target.value })} required />
            </div>
            <div>
              <label className="text-xs font-bold text-slate-500 uppercase">Due Date</label>
              <input type="date" className="w-full p-3 border rounded-xl mt-1" value={form.due_date}
                onChange={(e) => setForm({ ...form, due_date: e.target.value })} />
            </div>
          </div>
          <div className="grid grid-cols-2 gap-4">
            <div>
              <label className="text-xs font-bold text-slate-500 uppercase">Payee / Vendor</label>
              <input className="w-full p-3 border rounded-xl mt-1" value={form.vendor}
                onChange={(e) => setForm({ ...form, vendor: e.target.value })} />
            </div>
            <div>
              <label className="text-xs font-bold text-slate-500 uppercase">Payment Method</label>
              <select className="w-full p-3 border rounded-xl mt-1" value={form.payment_method}
                onChange={(e) => setForm({ ...form, payment_method: e.target.value })}>
                <option value="">—</option>
                <option value="cash">Cash</option>
                <option value="upi">UPI</option>
                <option value="bank_transfer">Bank Transfer</option>
                <option value="card">Card</option>
                <option value="cheque">Cheque</option>
              </select>
            </div>
          </div>
          <div>
            <label className="text-xs font-bold text-slate-500 uppercase">Receipt URL</label>
            <input className="w-full p-3 border rounded-xl mt-1" placeholder="Link to receipt photo/document"
              value={form.receipt_url} onChange={(e) => setForm({ ...form, receipt_url: e.target.value })} />
          </div>
          <div>
            <label className="text-xs font-bold text-slate-500 uppercase">Notes</label>
            <input className="w-full p-3 border rounded-xl mt-1" value={form.notes}
              onChange={(e) => setForm({ ...form, notes: e.target.value })} />
          </div>
          <div className="flex items-center gap-4">
            <label className="flex items-center gap-2 text-sm">
              <input type="checkbox" checked={form.recurring}
                onChange={(e) => setForm({ ...form, recurring: e.target.checked })} />
              Recurring expense
            </label>
            {form.recurring && <select className="p-2 border rounded-lg text-sm" value={form.recurrence_freq}
              onChange={(e) => setForm({ ...form, recurrence_freq: e.target.value })}>
              <option value="weekly">Weekly</option>
              <option value="monthly">Monthly</option>
              <option value="quarterly">Quarterly</option>
              <option value="yearly">Yearly</option>
            </select>}
          </div>
          {!editing && <label className="flex items-center gap-2 text-sm">
            <input type="checkbox" checked={form.mark_paid}
              onChange={(e) => setForm({ ...form, mark_paid: e.target.checked })} />
            Already paid (record payment now)
          </label>}
          <Button type="submit" variant="primary" loading={submitLoading} className="w-full">
            {editing ? "Save Changes" : "Record Expense"}
          </Button>
        </form>
      </Card>
    </div>}

    {/* Pay modal */}
    {payTarget && <div className="modal-overlay">
      <Card className="max-w-md w-full p-6 rounded-2xl bg-white">
        <div className="flex justify-between items-center mb-4">
          <h2 className="text-xl font-bold">Pay Expense</h2>
          <button onClick={() => setPayTarget(null)}><X className="h-5 w-5" /></button>
        </div>
        <p className="text-sm text-slate-500 mb-4">{payTarget.category} — <span className="font-bold text-slate-900">{money(payTarget.amount)}</span></p>
        <div className="space-y-4">
          <div>
            <label className="text-xs font-bold text-slate-500 uppercase">Paid Date</label>
            <input type="date" className="w-full p-3 border rounded-xl mt-1" value={payForm.paid_date}
              onChange={(e) => setPayForm({ ...payForm, paid_date: e.target.value })} />
          </div>
          <div>
            <label className="text-xs font-bold text-slate-500 uppercase">Payment Method</label>
            <select className="w-full p-3 border rounded-xl mt-1" value={payForm.payment_method}
              onChange={(e) => setPayForm({ ...payForm, payment_method: e.target.value })}>
              <option value="">—</option>
              <option value="cash">Cash</option>
              <option value="upi">UPI</option>
              <option value="bank_transfer">Bank Transfer</option>
              <option value="card">Card</option>
              <option value="cheque">Cheque</option>
            </select>
          </div>
          <div>
            <label className="text-xs font-bold text-slate-500 uppercase">Transaction Reference</label>
            <input className="w-full p-3 border rounded-xl mt-1" placeholder="UTR / receipt no."
              value={payForm.payment_reference}
              onChange={(e) => setPayForm({ ...payForm, payment_reference: e.target.value })} />
          </div>
          <div className="flex gap-2">
            <Button variant="primary" className="flex-1" onClick={payExpense}>Confirm Payment</Button>
            <Button variant="secondary" onClick={() => setPayTarget(null)}>Cancel</Button>
          </div>
        </div>
      </Card>
    </div>}

    {/* Cancel modal */}
    {cancelTarget && <div className="modal-overlay">
      <Card className="max-w-md w-full p-6 rounded-2xl bg-white">
        <div className="flex justify-between items-center mb-4">
          <h2 className="text-xl font-bold">Cancel Expense</h2>
          <button onClick={() => setCancelTarget(null)}><X className="h-5 w-5" /></button>
        </div>
        <p className="text-sm text-slate-500 mb-4">{cancelTarget.category} — {money(cancelTarget.amount)}. The record is preserved for audit.</p>
        <div className="space-y-4">
          <div>
            <label className="text-xs font-bold text-slate-500 uppercase">Reason (required)</label>
            <input className="w-full p-3 border rounded-xl mt-1" placeholder="Why is this expense being cancelled?"
              value={cancelReason} onChange={(e) => setCancelReason(e.target.value)} />
          </div>
          <div className="flex gap-2">
            <Button variant="primary" className="flex-1" disabled={!cancelReason.trim()} onClick={cancelExpense}>Cancel Expense</Button>
            <Button variant="secondary" onClick={() => setCancelTarget(null)}>Keep</Button>
          </div>
        </div>
      </Card>
    </div>}
  </div>;
};

export default Expenses;
