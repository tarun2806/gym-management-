import { useState, useEffect, useCallback, useRef } from "react";
import { Plus, Search, X, Printer, Banknote, Ban } from "lucide-react";
import { useToast } from "../../components/ui/Toast";
import { useOrganization } from "../../contexts/OrganizationContext";
import { api } from "../../lib/api";
import { memberService } from "../../lib/services";
import { Button, Card, LoadError, Modal, PageHeader, SearchInput, StatusBadge } from "../../components/ui";

const inr = (n) => `₹${Number(n || 0).toLocaleString("en-IN", { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`;
const STATUS_TONE = {
  draft: "neutral", unpaid: "warning", partially_paid: "info", paid: "success",
  overdue: "danger", cancelled: "neutral"
};
const STATUS_LABEL = {
  draft: "Draft", unpaid: "Unpaid", partially_paid: "Partially paid",
  paid: "Paid", overdue: "Overdue", cancelled: "Cancelled"
};

const emptyItem = () => ({ description: "", quantity: 1, unit_price: "" });
const emptyForm = () => ({
  member: null, memberQuery: "",
  issued_date: new Date().toISOString().split("T")[0],
  due_date: "", status: "unpaid",
  items: [emptyItem()], discount_amount: "", tax: "", notes: ""
});

const Billing = () => {
  const { notify } = useToast();
  const { currentOrganization } = useOrganization();
  const orgId = currentOrganization?.id ?? null;
  const [invoices, setInvoices] = useState([]);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState(null);
  const [search, setSearch] = useState("");
  const [statusFilter, setStatusFilter] = useState("all");
  const [detail, setDetail] = useState(null);
  const [showCreate, setShowCreate] = useState(false);
  const [form, setForm] = useState(emptyForm);
  const [submitLoading, setSubmitLoading] = useState(false);
  const [payTarget, setPayTarget] = useState(null);
  const [payForm, setPayForm] = useState({ amount: "", payment_method: "cash", transaction_ref: "", note: "" });
  const [payLoading, setPayLoading] = useState(false);
  const [cancelTarget, setCancelTarget] = useState(null);
  const [cancelReason, setCancelReason] = useState("");
  const [cancelLoading, setCancelLoading] = useState(false);
  // Member autocomplete state
  const [memberResults, setMemberResults] = useState([]);
  const [memberSearching, setMemberSearching] = useState(false);
  const memberDebounce = useRef(null);

  const fetchInvoices = useCallback(async () => {
    if (!orgId) return;
    try {
      setLoading(true);
      const rows = await api("/api/invoices", { scope: { orgId } });
      setInvoices(rows);
      setLoadError(null);
    } catch (err) {
      console.error("Error fetching invoices:", err);
      setLoadError(err?.message || "Failed to load invoices");
    } finally {
      setLoading(false);
    }
  }, [orgId]);

  useEffect(() => {
    if (orgId) fetchInvoices(); else setLoading(false);
  }, [orgId, fetchInvoices]);

  const openDetail = async (inv) => {
    try {
      const full = await api(`/api/invoices/${inv.id}`, { scope: { orgId } });
      setDetail(full);
    } catch (err) {
      notify(`Failed to load invoice: ${err.message}`, "error");
    }
  };

  // ── member autocomplete ──────────────────────────────────────────────
  const searchMembers = (q) => {
    setForm((f) => ({ ...f, memberQuery: q, member: q ? f.member : null }));
    if (memberDebounce.current) clearTimeout(memberDebounce.current);
    if (!q || q.trim().length < 2) { setMemberResults([]); return; }
    memberDebounce.current = setTimeout(async () => {
      setMemberSearching(true);
      try {
        setMemberResults(await memberService.lookup({ orgId }, q.trim()));
      } catch {
        setMemberResults([]);
      } finally {
        setMemberSearching(false);
      }
    }, 250);
  };

  // ── create ───────────────────────────────────────────────────────────
  const updateItem = (index, field, value) => {
    setForm((f) => {
      const items = f.items.map((it, i) => i === index ? { ...it, [field]: value } : it);
      return { ...f, items };
    });
  };
  const lineTotal = (it) => (parseFloat(it.quantity) || 0) * (parseFloat(it.unit_price) || 0);
  const formSubtotal = form.items.reduce((s, it) => s + lineTotal(it), 0);
  const formDiscount = parseFloat(form.discount_amount) || 0;
  const formTax = parseFloat(form.tax) || 0;
  const formTotal = Math.max(0, formSubtotal - formDiscount + formTax);

  const handleCreate = async (e) => {
    e.preventDefault();
    if (!form.member) { notify("Select a member for this invoice.", "error"); return; }
    if (form.items.some((it) => !it.description.trim() || !(parseFloat(it.unit_price) >= 0))) {
      notify("Every line item needs a description and a valid unit price.", "error"); return;
    }
    setSubmitLoading(true);
    try {
      await api("/api/invoices", {
        method: "POST",
        scope: { orgId },
        body: {
          member_id: form.member.id,
          issued_date: form.issued_date || undefined,
          due_date: form.due_date || undefined,
          status: form.status,
          items: form.items.map((it) => ({
            description: it.description.trim(),
            quantity: parseFloat(it.quantity) || 1,
            unit_price: parseFloat(it.unit_price) || 0
          })),
          discount_amount: formDiscount || undefined,
          tax: formTax || undefined,
          notes: form.notes || undefined
        }
      });
      setShowCreate(false);
      setForm(emptyForm());
      fetchInvoices();
      notify("Invoice created", "success");
    } catch (err) {
      notify(`Failed to create invoice: ${err.message}`, "error");
    } finally {
      setSubmitLoading(false);
    }
  };

  // ── issue draft ──────────────────────────────────────────────────────
  const handleIssue = async (inv) => {
    try {
      await api(`/api/invoices/${inv.id}/status`, {
        method: "PATCH", scope: { orgId }, body: { status: "unpaid" }
      });
      fetchInvoices();
      if (detail?.id === inv.id) openDetail(inv);
      notify("Invoice issued", "success");
    } catch (err) {
      notify(`Failed to issue invoice: ${err.message}`, "error");
    }
  };

  // ── record payment ───────────────────────────────────────────────────
  const openPayment = (inv) => {
    setPayTarget(inv);
    setPayForm({
      amount: String(inv.outstanding ?? ""),
      payment_method: "cash", transaction_ref: "", note: ""
    });
  };
  const handleRecordPayment = async (e) => {
    e.preventDefault();
    const amount = parseFloat(payForm.amount);
    if (!(amount > 0)) { notify("Enter a positive amount.", "error"); return; }
    setPayLoading(true);
    try {
      await api(`/api/invoices/${payTarget.id}/payments`, {
        method: "POST",
        scope: { orgId },
        body: {
          amount,
          payment_method: payForm.payment_method,
          transaction_ref: payForm.transaction_ref || undefined,
          note: payForm.note || undefined,
          idempotency_key: crypto.randomUUID()
        }
      });
      setPayTarget(null);
      fetchInvoices();
      if (detail) openDetail(detail);
      notify("Payment recorded — pending verification under Payments.", "success");
    } catch (err) {
      notify(`Failed to record payment: ${err.message}`, "error");
    } finally {
      setPayLoading(false);
    }
  };

  // ── cancel ───────────────────────────────────────────────────────────
  const handleCancel = async () => {
    if (!cancelReason.trim()) { notify("A cancellation reason is required.", "error"); return; }
    setCancelLoading(true);
    try {
      await api(`/api/invoices/${cancelTarget.id}/cancel`, {
        method: "POST", scope: { orgId }, body: { reason: cancelReason.trim() }
      });
      setCancelTarget(null);
      setCancelReason("");
      fetchInvoices();
      if (detail) openDetail(detail);
      notify("Invoice cancelled", "success");
    } catch (err) {
      notify(`Failed to cancel invoice: ${err.message}`, "error");
    } finally {
      setCancelLoading(false);
    }
  };

  const filtered = invoices.filter((i) => {
    if (statusFilter !== "all" && i.status !== statusFilter) return false;
    if (!search.trim()) return true;
    const q = search.trim().toLowerCase();
    return (i.invoice_number || "").toLowerCase().includes(q)
      || (i.member_name || "").toLowerCase().includes(q)
      || (i.member_phone || "").includes(q);
  });

  if (!orgId) {
    return <div className="flex h-[60vh] items-center justify-center">
      <p className="font-bold text-slate-500">Please select an organization first</p>
    </div>;
  }
  if (loading) {
    return <div className="flex h-[60vh] items-center justify-center">
      <div className="h-8 w-8 animate-spin rounded-full border-4 border-slate-900 border-t-transparent" />
    </div>;
  }
  if (loadError) {
    return <div className="p-6"><LoadError description={loadError} onRetry={fetchInvoices} /></div>;
  }

  const inputCls = "field-input";
  const labelCls = "mb-1 block text-[10px] font-bold uppercase tracking-widest text-slate-400";

  return (
    <div className="space-y-6 pb-12 animate-in fade-in duration-500">
      <PageHeader
        title="Billing & Invoices"
        subtitle="Create, track and settle member invoices."
        actions={<Button variant="primary" icon={Plus} onClick={() => { setForm(emptyForm()); setShowCreate(true); }}>New Invoice</Button>}
      />

      <div className="flex flex-col gap-3 sm:flex-row">
        <div className="flex-1"><SearchInput value={search} onChange={setSearch} placeholder="Search invoice #, member name or phone…" /></div>
        <select value={statusFilter} onChange={(e) => setStatusFilter(e.target.value)} className={`${inputCls} sm:w-48`}>
          <option value="all">All statuses</option>
          {Object.entries(STATUS_LABEL).map(([k, l]) => <option key={k} value={k}>{l}</option>)}
        </select>
      </div>

      {filtered.length === 0 ? (
        <Card className="rounded-2xl p-10 text-center text-sm font-semibold text-slate-400">
          No invoices yet — create your first invoice to bill a member.
        </Card>
      ) : (
        <div className="overflow-hidden rounded-2xl border border-slate-100 bg-white shadow-sm">
          <table className="w-full text-left">
            <thead>
              <tr className="border-b border-slate-100 bg-slate-50">
                <th className="px-5 py-3 text-[10px] font-bold uppercase tracking-widest text-slate-400">Invoice</th>
                <th className="px-5 py-3 text-[10px] font-bold uppercase tracking-widest text-slate-400">Member</th>
                <th className="px-5 py-3 text-[10px] font-bold uppercase tracking-widest text-slate-400">Due</th>
                <th className="px-5 py-3 text-right text-[10px] font-bold uppercase tracking-widest text-slate-400">Total</th>
                <th className="px-5 py-3 text-right text-[10px] font-bold uppercase tracking-widest text-slate-400">Outstanding</th>
                <th className="px-5 py-3 text-center text-[10px] font-bold uppercase tracking-widest text-slate-400">Status</th>
                <th className="px-5 py-3 text-right text-[10px] font-bold uppercase tracking-widest text-slate-400">Actions</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-50">
              {filtered.map((inv) => (
                <tr key={inv.id} className="hover:bg-slate-50/60">
                  <td className="px-5 py-3">
                    <button onClick={() => openDetail(inv)} className="font-bold text-slate-900 hover:text-indigo-600">{inv.invoice_number}</button>
                    <p className="text-[10px] font-semibold uppercase tracking-widest text-slate-400">{inv.issued_date || "—"}</p>
                  </td>
                  <td className="px-5 py-3">
                    <p className="text-sm font-semibold text-slate-800">{inv.member_name || "Unknown member"}</p>
                    <p className="text-[10px] font-semibold text-slate-400">{inv.member_plan || inv.member_phone || ""}</p>
                  </td>
                  <td className="px-5 py-3 text-xs font-semibold text-slate-600">{inv.due_date || "—"}</td>
                  <td className="px-5 py-3 text-right text-sm font-bold text-slate-900">{inr(inv.total)}</td>
                  <td className="px-5 py-3 text-right text-sm font-bold text-slate-700">{inr(inv.outstanding)}</td>
                  <td className="px-5 py-3 text-center">
                    <StatusBadge tone={STATUS_TONE[inv.status] || "slate"}>{STATUS_LABEL[inv.status] || inv.status}</StatusBadge>
                  </td>
                  <td className="px-5 py-3">
                    <div className="flex items-center justify-end gap-2">
                      {inv.status === "draft" && <Button size="sm" variant="outline" onClick={() => handleIssue(inv)}>Issue</Button>}
                      {["unpaid", "partially_paid", "overdue"].includes(inv.status) && (
                        <Button size="sm" variant="primary" icon={Banknote} onClick={() => openPayment(inv)}>Pay</Button>
                      )}
                      {!["paid", "cancelled"].includes(inv.status) && (
                        <Button size="sm" variant="ghost" icon={Ban} onClick={() => { setCancelTarget(inv); setCancelReason(""); }}>Cancel</Button>
                      )}
                    </div>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      {/* ── create modal ─────────────────────────────────────────── */}
      <Modal isOpen={showCreate} onClose={() => setShowCreate(false)} title="New Invoice" size="xl">
        <form onSubmit={handleCreate} className="space-y-5">
          <div className="relative">
            <label className={labelCls}>Member</label>
            {form.member ? (
              <div className="flex items-center justify-between rounded-xl border border-indigo-200 bg-indigo-50/50 px-4 py-3">
                <div>
                  <p className="text-sm font-bold text-slate-900">{form.member.name}</p>
                  <p className="text-[11px] font-semibold text-slate-500">
                    {[form.member.phone, form.member.email, form.member.plan_name].filter(Boolean).join(" · ")}
                    {form.member.account_status === "SUSPENDED" && " · Suspended"}
                  </p>
                </div>
                <button type="button" onClick={() => { setForm((f) => ({ ...f, member: null, memberQuery: "" })); setMemberResults([]); }}>
                  <X className="h-4 w-4 text-slate-400" />
                </button>
              </div>
            ) : (
              <>
                <div className="relative">
                  <Search className="absolute left-3.5 top-1/2 h-4 w-4 -translate-y-1/2 text-slate-400" />
                  <input
                    className={`${inputCls} pl-10`}
                    placeholder="Search by name, phone or email…"
                    value={form.memberQuery}
                    onChange={(e) => searchMembers(e.target.value)}
                    autoComplete="off"
                  />
                </div>
                {memberSearching && <p className="mt-1 text-[11px] font-semibold text-slate-400">Searching…</p>}
                {memberResults.length > 0 && (
                  <ul className="absolute z-10 mt-1 w-full overflow-hidden rounded-xl border border-slate-200 bg-white shadow-lg">
                    {memberResults.map((mm) => (
                      <li key={mm.id}>
                        <button type="button"
                          onClick={() => { setForm((f) => ({ ...f, member: mm, memberQuery: mm.name })); setMemberResults([]); }}
                          className="flex w-full flex-col px-4 py-2.5 text-left hover:bg-slate-50">
                          <span className="text-sm font-bold text-slate-900">{mm.name}</span>
                          <span className="text-[11px] font-semibold text-slate-500">
                            {[mm.phone, mm.email, mm.plan_name].filter(Boolean).join(" · ")}
                            {mm.account_status === "SUSPENDED" ? " · Suspended" : ""}
                          </span>
                        </button>
                      </li>
                    ))}
                  </ul>
                )}
              </>
            )}
          </div>

          <div className="grid grid-cols-2 gap-4">
            <div>
              <label className={labelCls}>Issued date</label>
              <input type="date" className={inputCls} value={form.issued_date} onChange={(e) => setForm((f) => ({ ...f, issued_date: e.target.value }))} />
            </div>
            <div>
              <label className={labelCls}>Due date</label>
              <input type="date" className={inputCls} value={form.due_date} onChange={(e) => setForm((f) => ({ ...f, due_date: e.target.value }))} />
            </div>
          </div>
          <div>
            <label className={labelCls}>Status</label>
            <select className={inputCls} value={form.status} onChange={(e) => setForm((f) => ({ ...f, status: e.target.value }))}>
              <option value="unpaid">Issued (unpaid)</option>
              <option value="draft">Draft</option>
            </select>
          </div>

          <div>
            <div className="mb-2 flex items-center justify-between">
              <label className={labelCls}>Line items</label>
              <Button type="button" variant="outline" size="sm" onClick={() => setForm((f) => ({ ...f, items: [...f.items, emptyItem()] }))}>+ Add item</Button>
            </div>
            <div className="space-y-2">
              {form.items.map((it, idx) => (
                <div key={idx} className="grid grid-cols-[1fr_80px_110px_90px_32px] items-center gap-2">
                  <input className={inputCls} placeholder="Description" value={it.description} onChange={(e) => updateItem(idx, "description", e.target.value)} />
                  <input type="number" min="0" step="0.5" className={inputCls} placeholder="Qty" value={it.quantity} onChange={(e) => updateItem(idx, "quantity", e.target.value)} />
                  <input type="number" min="0" step="0.01" className={inputCls} placeholder="Unit price ₹" value={it.unit_price} onChange={(e) => updateItem(idx, "unit_price", e.target.value)} />
                  <span className="text-right text-xs font-bold text-slate-700">{inr(lineTotal(it))}</span>
                  <button type="button" onClick={() => setForm((f) => ({ ...f, items: f.items.filter((_, i) => i !== idx) }))} disabled={form.items.length === 1}>
                    <X className="h-4 w-4 text-slate-300 hover:text-rose-500" />
                  </button>
                </div>
              ))}
            </div>
          </div>

          <div className="grid grid-cols-2 gap-4">
            <div>
              <label className={labelCls}>Discount (₹)</label>
              <input type="number" min="0" step="0.01" className={inputCls} value={form.discount_amount} onChange={(e) => setForm((f) => ({ ...f, discount_amount: e.target.value }))} />
            </div>
            <div>
              <label className={labelCls}>Tax (₹)</label>
              <input type="number" min="0" step="0.01" className={inputCls} value={form.tax} onChange={(e) => setForm((f) => ({ ...f, tax: e.target.value }))} />
            </div>
          </div>

          <div className="rounded-xl bg-slate-50 px-4 py-3 text-sm">
            <div className="flex justify-between text-slate-500"><span>Subtotal</span><span className="font-bold">{inr(formSubtotal)}</span></div>
            {formDiscount > 0 && <div className="flex justify-between text-slate-500"><span>Discount</span><span className="font-bold">−{inr(formDiscount)}</span></div>}
            {formTax > 0 && <div className="flex justify-between text-slate-500"><span>Tax</span><span className="font-bold">+{inr(formTax)}</span></div>}
            <div className="mt-1 flex justify-between border-t border-slate-200 pt-1 font-bold text-slate-900"><span>Total</span><span>{inr(formTotal)}</span></div>
          </div>

          <div>
            <label className={labelCls}>Notes</label>
            <textarea className={inputCls} rows={2} value={form.notes} onChange={(e) => setForm((f) => ({ ...f, notes: e.target.value }))} />
          </div>

          <Button type="submit" variant="primary" className="w-full" loading={submitLoading}>Create Invoice</Button>
        </form>
      </Modal>

      {/* ── detail modal ──────────────────────────────────────────── */}
      <Modal isOpen={!!detail} onClose={() => setDetail(null)} title={detail ? `Invoice ${detail.invoice_number}` : ""} size="lg">
        {detail && (
          <div className="space-y-5">
            <div className="grid grid-cols-2 gap-4 text-sm sm:grid-cols-4">
              <div><p className={labelCls}>Member</p><p className="font-bold text-slate-900">{detail.member_name || "—"}</p></div>
              <div><p className={labelCls}>Status</p><StatusBadge tone={STATUS_TONE[detail.status] || "slate"}>{STATUS_LABEL[detail.status] || detail.status}</StatusBadge></div>
              <div><p className={labelCls}>Due</p><p className="font-semibold text-slate-700">{detail.due_date || "—"}</p></div>
              <div><p className={labelCls}>Issued</p><p className="font-semibold text-slate-700">{detail.issued_date || "—"}</p></div>
            </div>

            <div>
              <p className={labelCls}>Items</p>
              <table className="w-full text-sm">
                <tbody className="divide-y divide-slate-100">
                  {(detail.items || []).map((it, idx) => (
                    <tr key={idx}>
                      <td className="py-2 font-semibold text-slate-800">{it.description}</td>
                      <td className="py-2 text-slate-500">{it.quantity} × {inr(it.unit_price)}</td>
                      <td className="py-2 text-right font-bold text-slate-900">{inr(it.line_total)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
              <div className="mt-2 space-y-0.5 border-t border-slate-100 pt-2 text-sm">
                <div className="flex justify-between text-slate-500"><span>Subtotal</span><span>{inr(detail.subtotal)}</span></div>
                {Number(detail.discount_amount) > 0 && <div className="flex justify-between text-slate-500"><span>Discount</span><span>−{inr(detail.discount_amount)}</span></div>}
                {Number(detail.tax) > 0 && <div className="flex justify-between text-slate-500"><span>Tax</span><span>+{inr(detail.tax)}</span></div>}
                <div className="flex justify-between font-bold text-slate-900"><span>Total</span><span>{inr(detail.total)}</span></div>
                <div className="flex justify-between font-bold text-emerald-600"><span>Paid</span><span>{inr(detail.amount_paid)}</span></div>
                <div className="flex justify-between font-bold text-rose-600"><span>Outstanding</span><span>{inr(detail.outstanding)}</span></div>
              </div>
            </div>

            <div>
              <p className={labelCls}>Payments</p>
              {(detail.payments || []).length === 0 ? (
                <p className="text-xs font-semibold text-slate-400">No payments recorded yet.</p>
              ) : (
                <ul className="divide-y divide-slate-100 text-sm">
                  {detail.payments.map((p) => (
                    <li key={p.id} className="flex flex-wrap items-center justify-between gap-2 py-2">
                      <span className="font-bold text-slate-800">{inr(p.amount)}</span>
                      <span className="text-xs font-semibold text-slate-500">
                        {p.payment_method} {p.transaction_ref ? `· ${p.transaction_ref}` : ""}
                      </span>
                      <StatusBadge tone={p.status === "completed" ? "success" : p.status === "pending" ? "warning" : "neutral"}>{p.status}</StatusBadge>
                    </li>
                  ))}
                </ul>
              )}
            </div>

            {detail.notes && <p className="rounded-xl bg-slate-50 p-3 text-sm text-slate-600">{detail.notes}</p>}
            {detail.cancel_reason && <p className="rounded-xl bg-rose-50 p-3 text-sm text-rose-700">Cancelled: {detail.cancel_reason}</p>}

            <div className="flex flex-wrap gap-2">
              {["unpaid", "partially_paid", "overdue"].includes(detail.status) && (
                <Button variant="primary" icon={Banknote} onClick={() => openPayment(detail)}>Record payment</Button>
              )}
              {!["paid", "cancelled", "draft"].includes(detail.status) && (
                <Button variant="outline" icon={Ban} onClick={() => { setCancelTarget(detail); setCancelReason(""); }}>Cancel invoice</Button>
              )}
              <Button variant="outline" icon={Printer} onClick={() => window.print()}>Print</Button>
            </div>
          </div>
        )}
      </Modal>

      {/* ── record payment modal ──────────────────────────────────── */}
      <Modal isOpen={!!payTarget} onClose={() => setPayTarget(null)} title={`Record payment — ${payTarget?.invoice_number || ""}`} size="md">
        {payTarget && (
          <form onSubmit={handleRecordPayment} className="space-y-4">
            <p className="text-sm text-slate-500">
              Outstanding: <span className="font-bold text-slate-900">{inr(payTarget.outstanding)}</span> · Member: {payTarget.member_name}
            </p>
            <div>
              <label className={labelCls}>Amount (₹)</label>
              <input type="number" min="0.01" step="0.01" max={payTarget.outstanding} required className={inputCls} value={payForm.amount} onChange={(e) => setPayForm((f) => ({ ...f, amount: e.target.value }))} />
            </div>
            <div className="grid grid-cols-2 gap-4">
              <div>
                <label className={labelCls}>Method</label>
                <select className={inputCls} value={payForm.payment_method} onChange={(e) => setPayForm((f) => ({ ...f, payment_method: e.target.value }))}>
                  {["cash", "upi", "qr", "card", "bank_transfer", "online", "other"].map((m) => <option key={m} value={m}>{m.replace("_", " ")}</option>)}
                </select>
              </div>
              <div>
                <label className={labelCls}>Reference (optional)</label>
                <input className={inputCls} value={payForm.transaction_ref} onChange={(e) => setPayForm((f) => ({ ...f, transaction_ref: e.target.value }))} />
              </div>
            </div>
            <div>
              <label className={labelCls}>Note (optional)</label>
              <input className={inputCls} value={payForm.note} onChange={(e) => setPayForm((f) => ({ ...f, note: e.target.value }))} />
            </div>
            <p className="text-[11px] font-semibold text-slate-400">Recorded as pending — verify it under Payments to count toward the balance.</p>
            <Button type="submit" variant="primary" className="w-full" loading={payLoading}>Record payment</Button>
          </form>
        )}
      </Modal>

      {/* ── cancel modal ──────────────────────────────────────────── */}
      <Modal isOpen={!!cancelTarget} onClose={() => setCancelTarget(null)} title={`Cancel ${cancelTarget?.invoice_number || ""}`} size="sm">
        <div className="space-y-4">
          <p className="text-sm text-slate-500">The invoice is kept for audit but can never be paid. This cannot be undone.</p>
          <div>
            <label className={labelCls}>Reason (required)</label>
            <textarea className={inputCls} rows={2} value={cancelReason} onChange={(e) => setCancelReason(e.target.value)} placeholder="e.g. Duplicate invoice, billed in error…" />
          </div>
          <div className="flex gap-2">
            <Button variant="primary" className="flex-1" loading={cancelLoading} onClick={handleCancel}>Cancel invoice</Button>
            <Button variant="outline" onClick={() => setCancelTarget(null)}>Keep</Button>
          </div>
        </div>
      </Modal>
    </div>
  );
};
export default Billing;
