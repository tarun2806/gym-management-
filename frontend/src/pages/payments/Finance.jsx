import { useState, useEffect, useCallback, useMemo } from "react";
import { TrendingUp, TrendingDown, Wallet, Users, Receipt, Landmark, RefreshCw } from "lucide-react";
import { useOrganization } from "../../contexts/OrganizationContext";
import { useCurrency } from "../../lib/currency";
import { financeService } from "../../lib/services";
import { Button, Card, LoadError } from "../../components/ui";

const PRESETS = [
  { key: "today", label: "Today" },
  { key: "week", label: "This week" },
  { key: "month", label: "This month" },
  { key: "lastmonth", label: "Last month" },
  { key: "quarter", label: "This quarter" },
  { key: "year", label: "This year" },
  { key: "custom", label: "Custom" }
];

function presetRange(key) {
  const now = new Date();
  const iso = (d) => d.toISOString().slice(0, 10);
  const startOfMonth = new Date(now.getFullYear(), now.getMonth(), 1);
  switch (key) {
    case "today": return { from: iso(now), to: iso(now) };
    case "week": {
      const d = new Date(now);
      d.setDate(d.getDate() - d.getDay());
      return { from: iso(d), to: iso(now) };
    }
    case "month": return { from: iso(startOfMonth), to: iso(now) };
    case "lastmonth": {
      const f = new Date(now.getFullYear(), now.getMonth() - 1, 1);
      const t = new Date(now.getFullYear(), now.getMonth(), 0);
      return { from: iso(f), to: iso(t) };
    }
    case "quarter": {
      const q = Math.floor(now.getMonth() / 3);
      return { from: iso(new Date(now.getFullYear(), q * 3, 1)), to: iso(now) };
    }
    case "year": return { from: iso(new Date(now.getFullYear(), 0, 1)), to: iso(now) };
    default: return null;
  }
}

const Finance = () => {
  const { currentOrganization, currentBranch, branches } = useOrganization();
  const cur = useCurrency();
  const [preset, setPreset] = useState("month");
  const [customFrom, setCustomFrom] = useState("");
  const [customTo, setCustomTo] = useState("");
  const [branchFilter, setBranchFilter] = useState("");
  const [summary, setSummary] = useState(null);
  const [pl, setPl] = useState(null);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState(null);

  const range = useMemo(() => {
    if (preset === "custom") {
      return customFrom && customTo ? { from: customFrom, to: customTo } : null;
    }
    return presetRange(preset);
  }, [preset, customFrom, customTo]);

  const orgId = currentOrganization?.id;
  const scope = useMemo(() => ({ orgId }), [orgId]);
  const branchId = branchFilter || currentBranch?.id || undefined;

  const load = useCallback(async () => {
    if (!orgId || !range) return;
    try {
      setLoading(true);
      const [s, p] = await Promise.all([
        financeService.summary(scope, { ...range, branchId }),
        financeService.pl(scope, { ...range, branchId })
      ]);
      setSummary(s);
      setPl(p);
      setLoadError(null);
    } catch (err) {
      console.error("Finance load failed:", err);
      setLoadError(err?.message || "Failed to load financial data");
    } finally {
      setLoading(false);
    }
  }, [orgId, scope, range, branchId]);

  useEffect(() => { load(); }, [load]);

  const money = (v) => cur.format(Number(v ?? 0));
  const signed = (v) => {
    const n = Number(v ?? 0);
    return `${n < 0 ? "-" : ""}${cur.format(Math.abs(n))}`;
  };

  if (!currentOrganization) {
    return <div className="h-[60vh] flex items-center justify-center">
      <p className="text-slate-500 font-bold">Please select an organization first</p>
    </div>;
  }
  if (loadError && !summary) {
    return <div className="p-6"><LoadError description={loadError} onRetry={load} /></div>;
  }

  const cards = summary ? [
    { label: "Revenue", value: money(summary.revenue), icon: TrendingUp, tone: "text-emerald-600" },
    { label: "Refunds", value: money(summary.refunds), icon: TrendingDown, tone: "text-rose-600" },
    { label: "Net Revenue", value: money(summary.net_revenue), icon: Wallet, tone: "text-brand-600" },
    { label: "Operating Expenses", value: money(summary.operating_expenses), icon: Receipt, tone: "text-amber-600" },
    { label: "Staff Costs", value: money(summary.staff_costs), icon: Landmark, tone: "text-violet-600" },
    { label: "Net Profit", value: signed(summary.net_profit), icon: summary.net_profit >= 0 ? TrendingUp : TrendingDown, tone: Number(summary.net_profit) >= 0 ? "text-emerald-600" : "text-rose-600" },
    { label: "Pending Payments", value: `${summary.pending_payments_count} · ${money(summary.pending_payments_amount)}`, icon: Receipt, tone: "text-amber-600" },
    { label: "Outstanding Invoices", value: money(summary.outstanding_invoices), icon: Receipt, tone: "text-orange-600" },
    { label: "Unpaid Payroll", value: money(summary.unpaid_payroll), icon: Users, tone: "text-slate-600" }
  ] : [];

  return <div className="space-y-6 pb-12 animate-in fade-in duration-500">
    <div className="flex flex-wrap justify-between items-center gap-3">
      <h1 className="page-title">Finance</h1>
      <Button variant="secondary" size="sm" icon={RefreshCw} onClick={load} loading={loading}>Refresh</Button>
    </div>

    {/* Filters */}
    <Card className="p-4 rounded-xl border-0 shadow bg-white">
      <div className="flex flex-wrap gap-2 items-center">
        {PRESETS.map((p) => (
          <button key={p.key}
            onClick={() => setPreset(p.key)}
            className={`px-3 py-1.5 rounded-lg text-xs font-bold transition ${preset === p.key ? "bg-slate-900 text-white" : "bg-slate-100 text-slate-600 hover:bg-slate-200"}`}>
            {p.label}
          </button>
        ))}
        {preset === "custom" && <>
          <input type="date" value={customFrom} onChange={(e) => setCustomFrom(e.target.value)} className="p-2 border rounded-lg text-sm" />
          <span className="text-slate-400 text-sm">to</span>
          <input type="date" value={customTo} onChange={(e) => setCustomTo(e.target.value)} className="p-2 border rounded-lg text-sm" />
        </>}
        {branches.length > 0 && <select value={branchFilter} onChange={(e) => setBranchFilter(e.target.value)} className="p-2 border rounded-lg text-sm ml-auto">
          <option value="">All branches{currentBranch ? ` (showing ${currentBranch.name})` : ""}</option>
          {branches.map((b) => <option key={b.id} value={b.id}>{b.name}</option>)}
        </select>}
      </div>
      {summary && <p className="text-xs text-slate-400 mt-2">{summary.from} → {summary.to} · cash basis · {cur.code}</p>}
    </Card>

    {loading && !summary ? (
      <div className="h-[40vh] flex items-center justify-center">
        <div className="animate-spin h-8 w-8 border-4 border-slate-900 border-t-transparent rounded-full" />
      </div>
    ) : summary && <>
      {/* KPI cards */}
      <div className="grid grid-cols-2 md:grid-cols-3 xl:grid-cols-5 gap-4">
        {cards.map((c) => <Card key={c.label} className="p-4 rounded-xl border-0 shadow bg-white">
          <div className="flex items-center gap-2 mb-1">
            <c.icon className={`h-4 w-4 ${c.tone}`} />
            <p className="text-[11px] font-bold uppercase tracking-wide text-slate-400">{c.label}</p>
          </div>
          <p className={`text-lg font-extrabold ${c.tone}`}>{c.value}</p>
        </Card>)}
      </div>

      <div className="grid lg:grid-cols-2 gap-6">
        {/* P&L */}
        {pl && <Card className="p-5 rounded-xl border-0 shadow bg-white">
          <h2 className="font-bold text-slate-900 mb-3">Profit &amp; Loss <span className="text-xs font-normal text-slate-400">(cash basis)</span></h2>
          <div className="space-y-1.5 text-sm">
            <Row label="Membership payments" value={pl.revenue?.membership} cur={cur} />
            <Row label="Invoice payments" value={pl.revenue?.invoices} cur={cur} />
            <Row label="Other income" value={pl.revenue?.other} cur={cur} />
            <Row label="Gross revenue" value={pl.revenue?.gross} cur={cur} bold />
            <Row label="Refunds & reversals" value={neg(pl.refunds_and_reversals)} cur={cur} />
            <Row label="Net revenue" value={pl.net_revenue} cur={cur} bold />
            <div className="border-t my-2" />
            {Object.entries(pl.operating_expenses || {}).map(([cat, amt]) =>
              <Row key={cat} label={cat} value={neg(amt)} cur={cur} />)}
            <Row label="Total operating expenses" value={neg(pl.total_operating_expenses)} cur={cur} bold />
            <Row label="Staff costs (payroll)" value={neg(pl.staff_costs)} cur={cur} bold />
            <div className="border-t my-2" />
            <Row label="Net profit" value={pl.net_profit} cur={cur} bold big />
            <Row label="Profit margin" value={`${Number(pl.profit_margin_pct ?? 0).toFixed(1)}%`} plain />
          </div>
        </Card>}

        {/* Breakdowns */}
        <div className="space-y-6">
          <Card className="p-5 rounded-xl border-0 shadow bg-white">
            <h2 className="font-bold text-slate-900 mb-3">Expenses by category</h2>
            <Breakdown data={summary.expense_by_category} cur={cur} empty="No expenses in period" />
          </Card>
          <Card className="p-5 rounded-xl border-0 shadow bg-white">
            <h2 className="font-bold text-slate-900 mb-3">Revenue by source</h2>
            <Breakdown data={summary.revenue_by_source} cur={cur} empty="No revenue in period" />
          </Card>
        </div>
      </div>

      {/* Branch performance */}
      {summary.branch_breakdown?.length > 0 && <Card className="p-5 rounded-xl border-0 shadow bg-white overflow-x-auto">
        <h2 className="font-bold text-slate-900 mb-3">Branch performance</h2>
        <table className="w-full text-sm">
          <thead><tr className="text-left text-[11px] uppercase text-slate-400">
            <th className="pb-2">Branch</th><th className="pb-2 text-right">Revenue</th>
            <th className="pb-2 text-right">Expenses</th><th className="pb-2 text-right">Net</th>
          </tr></thead>
          <tbody>
            {summary.branch_breakdown.map((b) => <tr key={b.branch_id ?? "org"} className="border-t">
              <td className="py-2 font-medium">{b.branch_name}</td>
              <td className="py-2 text-right">{money(b.revenue)}</td>
              <td className="py-2 text-right">{money(b.expenses)}</td>
              <td className={`py-2 text-right font-bold ${Number(b.net) >= 0 ? "text-emerald-600" : "text-rose-600"}`}>{signed(b.net)}</td>
            </tr>)}
          </tbody>
        </table>
      </Card>}

      {/* Monthly trend */}
      {summary.monthly_trend?.length > 0 && <Card className="p-5 rounded-xl border-0 shadow bg-white overflow-x-auto">
        <h2 className="font-bold text-slate-900 mb-3">Monthly trend</h2>
        <table className="w-full text-sm">
          <thead><tr className="text-left text-[11px] uppercase text-slate-400">
            <th className="pb-2">Month</th><th className="pb-2 text-right">Revenue</th>
            <th className="pb-2 text-right">Expenses</th><th className="pb-2 text-right">Net</th>
          </tr></thead>
          <tbody>
            {summary.monthly_trend.map((m) => <tr key={m.month} className="border-t">
              <td className="py-2 font-medium">{m.month}</td>
              <td className="py-2 text-right">{money(m.revenue)}</td>
              <td className="py-2 text-right">{money(m.expenses)}</td>
              <td className={`py-2 text-right font-bold ${Number(m.net) >= 0 ? "text-emerald-600" : "text-rose-600"}`}>{signed(m.net)}</td>
            </tr>)}
          </tbody>
        </table>
      </Card>}
    </>}
  </div>;
};

const neg = (v) => v == null ? v : -Number(v);

function Row({ label, value, cur, bold, big, plain }) {
  if (plain) return <div className="flex justify-between text-sm">
    <span className="text-slate-500">{label}</span><span className="font-semibold">{value}</span>
  </div>;
  const n = Number(value ?? 0);
  const negative = n < 0;
  return <div className={`flex justify-between ${bold ? "font-bold" : ""} ${big ? "text-base" : "text-sm"}`}>
    <span className={bold ? "text-slate-700" : "text-slate-500"}>{label}</span>
    <span className={negative ? "text-rose-600" : "text-slate-900"}>{negative ? "-" : ""}{cur.format(Math.abs(n))}</span>
  </div>;
}

function Breakdown({ data, cur, empty }) {
  const entries = Object.entries(data || {});
  if (entries.length === 0) return <p className="text-sm text-slate-400">{empty}</p>;
  const total = entries.reduce((a, [, v]) => a + Number(v), 0);
  return <div className="space-y-2">
    {entries.sort((a, b) => Number(b[1]) - Number(a[1])).map(([k, v]) => (
      <div key={k}>
        <div className="flex justify-between text-sm">
          <span className="text-slate-600 capitalize">{k.replace(/_/g, " ")}</span>
          <span className="font-semibold">{cur.format(Number(v))}</span>
        </div>
        <div className="h-1.5 bg-slate-100 rounded-full mt-1">
          <div className="h-1.5 bg-brand-500 rounded-full" style={{ width: `${total > 0 ? (Number(v) / total) * 100 : 0}%` }} />
        </div>
      </div>
    ))}
  </div>;
}

export default Finance;
