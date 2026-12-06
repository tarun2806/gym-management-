import { useState, useEffect, useCallback, useRef, useMemo } from "react";
import { Plus, DollarSign, CheckCircle, X, Briefcase, Printer, Search } from "lucide-react";
import { useToast } from "../../components/ui/Toast";
import { useOrganization } from "../../contexts/OrganizationContext";
import { useCurrency } from "../../lib/currency";
import { api } from "../../lib/api";
import { financeService } from "../../lib/services";
import { Button, Card, LoadError } from "../../components/ui";

const EMPTY_FORM = {
  employee_id: "",
  employee_type: "staff",
  period_start: new Date().toISOString().slice(0, 7) + "-01",
  period_end: new Date().toISOString().slice(0, 10),
  base_salary: "",
  allowances: "",
  bonuses: "",
  overtime: "",
  deductions: "",
  advance_adjustments: "",
  notes: ""
};

const Payroll = () => {
  const { notify } = useToast();
  const { currentOrganization } = useOrganization();
  const cur = useCurrency();
  const [payrollEntries, setPayrollEntries] = useState([]);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState(null);
  const [showAddModal, setShowAddModal] = useState(false);
  const [form, setForm] = useState(EMPTY_FORM);
  const [submitLoading, setSubmitLoading] = useState(false);
  const [empQuery, setEmpQuery] = useState("");
  const [empResults, setEmpResults] = useState([]);
  const [empSearching, setEmpSearching] = useState(false);
  const [selectedEmp, setSelectedEmp] = useState(null);
  const [payTarget, setPayTarget] = useState(null);
  const [payForm, setPayForm] = useState({ payment_method: "bank_transfer", transaction_reference: "" });
  const [payslip, setPayslip] = useState(null);
  const debounceRef = useRef(null);
  const money = (v) => cur.format(Number(v ?? 0));

  const orgId = currentOrganization?.id;
  const scope = useMemo(() => ({ orgId }), [orgId]);

  const fetchPayroll = useCallback(async () => {
    if (!currentOrganization) return;
    try {
      setLoading(true);
      const rows = await api("/api/payroll", { scope });
      setPayrollEntries(rows.map((r) => ({ id: String(r.id), ...r })));
      setLoadError(null);
    } catch (err) {
      console.error("Error fetching payroll:", err);
      setLoadError(err?.message || "Failed to load payroll");
    } finally {
      setLoading(false);
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [orgId]);

  useEffect(() => {
    if (orgId) fetchPayroll();
    else setLoading(false);
  }, [orgId, fetchPayroll]);

  // Employee autocomplete
  useEffect(() => {
    if (!showAddModal || !orgId) return;
    clearTimeout(debounceRef.current);
    debounceRef.current = setTimeout(async () => {
      try {
        setEmpSearching(true);
        const rows = await financeService.employees(scope, { q: empQuery || undefined });
        setEmpResults(rows);
      } catch {
        setEmpResults([]);
      } finally {
        setEmpSearching(false);
      }
    }, 250);
    return () => clearTimeout(debounceRef.current);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [empQuery, showAddModal, orgId]);

  const num = (v) => (v === "" || v == null ? 0 : Number(v) || 0);
  const netPreview = num(form.base_salary) + num(form.allowances) + num(form.bonuses)
    + num(form.overtime) - num(form.deductions) - num(form.advance_adjustments);

  const resetForm = () => {
    setForm(EMPTY_FORM);
    setEmpQuery("");
    setSelectedEmp(null);
    setEmpResults([]);
  };

  const handleAddPayroll = async (e) => {
    e.preventDefault();
    if (!currentOrganization || !selectedEmp) return;
    setSubmitLoading(true);
    try {
      await api("/api/payroll", {
        method: "POST",
        scope,
        body: {
          employee_id: selectedEmp.employee_id,
          employee_type: selectedEmp.employee_type,
          period_start: form.period_start,
          period_end: form.period_end,
          base_salary: num(form.base_salary),
          allowances: num(form.allowances),
          bonuses: num(form.bonuses),
          overtime: num(form.overtime),
          deductions: num(form.deductions),
          advance_adjustments: num(form.advance_adjustments),
          notes: form.notes
        }
      });
      setShowAddModal(false);
      resetForm();
      fetchPayroll();
      notify("Payroll draft created", "success");
    } catch (err) {
      notify(`Failed to create payroll: ${err.message}`, "error");
    } finally {
      setSubmitLoading(false);
    }
  };

  const setStatus = async (entry, status, extra = {}) => {
    try {
      await api(`/api/payroll/${entry.id}/status`, {
        method: "PATCH",
        scope: { orgId: currentOrganization?.id },
        body: { status, ...extra }
      });
      fetchPayroll();
      notify(status === "paid" ? "Payroll marked as paid" : `Payroll ${status}`, "success");
      if (status !== "paid") setPayTarget(null);
    } catch (err) {
      notify(`Failed: ${err.message}`, "error");
    }
  };

  const openPayslip = async (entry) => {
    try {
      const slip = await api(`/api/payroll/${entry.id}/payslip`, { scope: { orgId: currentOrganization?.id } });
      setPayslip(slip);
    } catch (err) {
      notify(`Failed to load payslip: ${err.message}`, "error");
    }
  };

  const statusBadge = (s) => ({
    paid: "bg-emerald-50 text-emerald-700",
    processed: "bg-brand-50 text-brand-700",
    cancelled: "bg-rose-50 text-rose-700"
  }[s] || "bg-amber-50 text-amber-700");

  if (loading) {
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
    return <div className="p-6"><LoadError description={loadError} onRetry={fetchPayroll} /></div>;
  }

  return <div className="space-y-6 pb-12 animate-in fade-in duration-500">
    <div className="flex justify-between items-center">
      <h1 className="page-title">Payroll</h1>
      <Button variant="primary" icon={Plus} onClick={() => { resetForm(); setShowAddModal(true); }}>New Payroll Entry</Button>
    </div>

    <div className="space-y-4">
      {payrollEntries.length === 0 && <Card className="p-8 text-center text-slate-400">
        No payroll entries yet. Create a draft for an employee and pay period.
      </Card>}
      {payrollEntries.map((entry) => <Card key={entry.id} className="rounded-xl border-0 shadow bg-white p-4">
        <div className="flex items-center justify-between mb-4">
          <div className="flex items-center gap-4">
            <Briefcase className="h-8 w-8 text-slate-400" />
            <div>
              <p className="font-bold text-slate-900">{entry.employee_name || "Unknown employee"}</p>
              <p className="text-xs text-slate-500 capitalize">{entry.employee_type} • {entry.period_start} to {entry.period_end}</p>
            </div>
          </div>
          <span className={`px-2 py-1 rounded-full text-[9px] font-bold uppercase ${statusBadge(entry.status)}`}>
            {entry.status}
          </span>
        </div>
        <div className="grid grid-cols-3 md:grid-cols-6 gap-3 text-sm">
          <div><p className="text-slate-400 text-xs">Basic</p><p className="font-bold">{money(entry.base_salary)}</p></div>
          <div><p className="text-slate-400 text-xs">Allowances</p><p className="font-bold">{money(entry.allowances)}</p></div>
          <div><p className="text-slate-400 text-xs">Bonus/OT</p><p className="font-bold">{money(Number(entry.bonuses || 0) + Number(entry.overtime || 0) + Number(entry.commission || 0))}</p></div>
          <div><p className="text-slate-400 text-xs">Deductions</p><p className="font-bold text-rose-600">-{money(Number(entry.deductions || 0) + Number(entry.advance_adjustments || 0))}</p></div>
          <div><p className="text-slate-400 text-xs">Net Pay</p><p className="font-bold text-emerald-600">{money(entry.net_pay)}</p></div>
          <div><p className="text-slate-400 text-xs">Paid via</p><p className="font-bold">{entry.payment_method || "—"}</p></div>
        </div>
        <div className="mt-4 flex gap-2 flex-wrap">
          {entry.status === "draft" && <>
            <Button variant="primary" size="sm" onClick={() => setStatus(entry, "processed")} icon={CheckCircle}>Process</Button>
            <Button variant="secondary" size="sm" onClick={() => { setPayTarget(entry); setPayForm({ payment_method: "bank_transfer", transaction_reference: "" }); }}>Pay</Button>
          </>}
          {entry.status === "processed" && <Button variant="primary" size="sm" onClick={() => { setPayTarget(entry); setPayForm({ payment_method: "bank_transfer", transaction_reference: "" }); }} icon={DollarSign}>Mark Paid</Button>}
          <Button variant="secondary" size="sm" icon={Printer} onClick={() => openPayslip(entry)}>Payslip</Button>
        </div>
      </Card>)}
    </div>

    {/* New payroll modal */}
    {showAddModal && <div className="modal-overlay">
      <Card className="max-w-2xl w-full p-6 rounded-2xl bg-white max-h-[90vh] overflow-y-auto">
        <div className="flex justify-between items-center mb-4">
          <h2 className="text-xl font-bold">New Payroll Entry</h2>
          <button onClick={() => setShowAddModal(false)}><X className="h-5 w-5" /></button>
        </div>
        <form onSubmit={handleAddPayroll} className="space-y-4">
          {/* Employee selector */}
          <div>
            <label className="text-xs font-bold text-slate-500 uppercase">Employee *</label>
            {selectedEmp ? (
              <div className="mt-1 flex items-center justify-between p-3 border rounded-xl bg-slate-50">
                <div>
                  <p className="font-bold text-slate-900">{selectedEmp.employee_name}</p>
                  <p className="text-xs text-slate-500 capitalize">{selectedEmp.employee_type} • {selectedEmp.role} • {selectedEmp.branch_name}</p>
                </div>
                <button type="button" onClick={() => { setSelectedEmp(null); setEmpQuery(""); }} className="text-xs text-rose-600 font-bold">Change</button>
              </div>
            ) : (
              <div className="relative mt-1">
                <Search className="absolute left-3 top-1/2 -translate-y-1/2 h-4 w-4 text-slate-400" />
                <input className="w-full p-3 pl-9 border rounded-xl" placeholder="Search by name or email…"
                  value={empQuery} onChange={(e) => setEmpQuery(e.target.value)} required />
                {(empResults.length > 0 || empSearching) && (
                  <div className="absolute z-10 mt-1 w-full bg-white border rounded-xl shadow-lg max-h-56 overflow-y-auto">
                    {empSearching && <p className="p-3 text-xs text-slate-400">Searching…</p>}
                    {empResults.map((emp) => (
                      <button type="button" key={`${emp.employee_type}-${emp.employee_id}`}
                        onClick={() => { setSelectedEmp(emp); setEmpResults([]); }}
                        className="w-full text-left px-3 py-2 hover:bg-slate-50 border-b last:border-0">
                        <p className="font-bold text-sm text-slate-900">{emp.employee_name}</p>
                        <p className="text-xs text-slate-500 capitalize">{emp.employee_type} • {emp.role} • {emp.branch_name}{emp.email ? ` • ${emp.email}` : ""}</p>
                      </button>
                    ))}
                    {!empSearching && empResults.length === 0 && empQuery &&
                      <p className="p-3 text-xs text-slate-400">No employees found</p>}
                  </div>
                )}
              </div>
            )}
          </div>

          <div className="grid grid-cols-2 gap-4">
            <div>
              <label className="text-xs font-bold text-slate-500 uppercase">Period Start *</label>
              <input type="date" className="w-full p-3 border rounded-xl mt-1" value={form.period_start}
                onChange={(e) => setForm({ ...form, period_start: e.target.value })} required />
            </div>
            <div>
              <label className="text-xs font-bold text-slate-500 uppercase">Period End *</label>
              <input type="date" className="w-full p-3 border rounded-xl mt-1" value={form.period_end}
                onChange={(e) => setForm({ ...form, period_end: e.target.value })} required />
            </div>
          </div>

          <div className="grid grid-cols-2 md:grid-cols-3 gap-4">
            <MoneyField label="Basic Salary *" value={form.base_salary} onChange={(v) => setForm({ ...form, base_salary: v })} required />
            <MoneyField label="Allowances" value={form.allowances} onChange={(v) => setForm({ ...form, allowances: v })} />
            <MoneyField label="Bonus" value={form.bonuses} onChange={(v) => setForm({ ...form, bonuses: v })} />
            <MoneyField label="Overtime" value={form.overtime} onChange={(v) => setForm({ ...form, overtime: v })} />
            <MoneyField label="Deductions" value={form.deductions} onChange={(v) => setForm({ ...form, deductions: v })} />
            <MoneyField label="Advance Recovery" value={form.advance_adjustments} onChange={(v) => setForm({ ...form, advance_adjustments: v })} />
          </div>

          <div>
            <label className="text-xs font-bold text-slate-500 uppercase">Notes</label>
            <input className="w-full p-3 border rounded-xl mt-1" value={form.notes}
              onChange={(e) => setForm({ ...form, notes: e.target.value })} />
          </div>

          <div className="p-3 bg-slate-50 rounded-xl flex justify-between items-center">
            <span className="text-sm font-bold text-slate-600">Net Salary (preview)</span>
            <span className={`text-lg font-extrabold ${netPreview < 0 ? "text-rose-600" : "text-emerald-600"}`}>{money(netPreview)}</span>
          </div>
          {netPreview < 0 && <p className="text-xs text-rose-600">Net pay cannot be negative — reduce deductions or advances.</p>}

          <Button type="submit" variant="primary" loading={submitLoading} disabled={!selectedEmp || netPreview < 0}>Create Draft</Button>
        </form>
      </Card>
    </div>}

    {/* Pay modal */}
    {payTarget && <div className="modal-overlay">
      <Card className="max-w-md w-full p-6 rounded-2xl bg-white">
        <div className="flex justify-between items-center mb-4">
          <h2 className="text-xl font-bold">Pay {payTarget.employee_name}</h2>
          <button onClick={() => setPayTarget(null)}><X className="h-5 w-5" /></button>
        </div>
        <p className="text-sm text-slate-500 mb-4">Net pay: <span className="font-bold text-slate-900">{money(payTarget.net_pay)}</span></p>
        <div className="space-y-4">
          <div>
            <label className="text-xs font-bold text-slate-500 uppercase">Payment Method</label>
            <select className="w-full p-3 border rounded-xl mt-1" value={payForm.payment_method}
              onChange={(e) => setPayForm({ ...payForm, payment_method: e.target.value })}>
              <option value="bank_transfer">Bank Transfer</option>
              <option value="cash">Cash</option>
              <option value="upi">UPI</option>
              <option value="cheque">Cheque</option>
              <option value="other">Other</option>
            </select>
          </div>
          <div>
            <label className="text-xs font-bold text-slate-500 uppercase">Transaction Reference</label>
            <input className="w-full p-3 border rounded-xl mt-1" placeholder="UTR / txn id / cheque no."
              value={payForm.transaction_reference}
              onChange={(e) => setPayForm({ ...payForm, transaction_reference: e.target.value })} />
          </div>
          <div className="flex gap-2">
            <Button variant="primary" className="flex-1" onClick={() => setStatus(payTarget, "paid", payForm)}>Confirm Payment</Button>
            <Button variant="secondary" onClick={() => setPayTarget(null)}>Cancel</Button>
          </div>
        </div>
      </Card>
    </div>}

    {/* Payslip modal */}
    {payslip && <div className="modal-overlay">
      <Card className="max-w-md w-full p-6 rounded-2xl bg-white">
        <div className="flex justify-between items-center mb-4">
          <h2 className="text-xl font-bold">Payslip</h2>
          <div className="flex gap-2">
            <Button variant="secondary" size="sm" icon={Printer} onClick={() => window.print()}>Print</Button>
            <button onClick={() => setPayslip(null)}><X className="h-5 w-5" /></button>
          </div>
        </div>
        <div className="space-y-1 text-sm">
          <p className="font-bold text-lg">{payslip.employee_name}</p>
          <p className="text-slate-500 capitalize">{payslip.employee_type} • {payslip.period_start} to {payslip.period_end}</p>
          <div className="border-t my-3" />
          <SlipRow label="Basic Salary" value={payslip.base_salary} cur={cur} />
          <SlipRow label="Commission" value={payslip.commission} cur={cur} />
          <SlipRow label="Bonus" value={payslip.bonuses} cur={cur} />
          <SlipRow label="Allowances" value={payslip.allowances} cur={cur} />
          <SlipRow label="Overtime" value={payslip.overtime} cur={cur} />
          <SlipRow label="Deductions" value={payslip.deductions} cur={cur} negative />
          <SlipRow label="Advance Recovery" value={payslip.advance_adjustments} cur={cur} negative />
          <div className="border-t my-2" />
          <div className="flex justify-between font-extrabold text-base">
            <span>Net Pay</span><span className="text-emerald-600">{cur.format(Number(payslip.net_pay))}</span>
          </div>
          <p className="text-xs text-slate-400 mt-3">Status: {payslip.status}{payslip.payment_method ? ` • ${payslip.payment_method}` : ""}{payslip.transaction_reference ? ` • Ref: ${payslip.transaction_reference}` : ""}</p>
        </div>
      </Card>
    </div>}
  </div>;
};

function MoneyField({ label, value, onChange, required }) {
  return <div>
    <label className="text-xs font-bold text-slate-500 uppercase">{label}</label>
    <input type="number" min="0" step="0.01" className="w-full p-3 border rounded-xl mt-1" value={value}
      placeholder={label.replace(" *", "")}
      onChange={(e) => onChange(e.target.value)} required={required} />
  </div>;
}

function SlipRow({ label, value, cur, negative }) {
  const n = Number(value || 0);
  if (n === 0) return null;
  return <div className="flex justify-between">
    <span className="text-slate-500">{label}</span>
    <span className={negative ? "text-rose-600" : ""}>{negative ? "-" : ""}{cur.format(Math.abs(n))}</span>
  </div>;
}

export default Payroll;
