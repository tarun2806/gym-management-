import { useMemo, useState } from "react";
import { X, Plus, Trash2, Eye, Star } from "lucide-react";
import { Button, Card } from "../ui";
import { planService } from "../../lib/services";
import {
  ACCESS_TYPES,
  BILLING_TYPES,
  CURRENCIES,
  DURATION_UNITS,
  PLAN_STATUSES,
  validatePlan
} from "../../lib/plans";
import { parseList, toDateTimeLocal, fromDateTimeLocal, durationLabel } from "../../lib/planPricing";
import PlanPrice from "./PlanPrice";

const EMPTY_FORM = {
  name: "",
  short_description: "",
  description: "",
  price: "",
  discount_price: "",
  currency: "INR",
  billing_type: "one_time",
  status: "active",
  is_featured: false,
  access_type: "full",
  visit_limit: "",
  member_capacity: 1,
  duration_value: 1,
  duration_unit: "month",
  benefits: [""],
  offer_title: "",
  offer_description: "",
  offer_start_at: "",
  offer_end_at: ""
};

const formFromPlan = (plan) => ({
  ...EMPTY_FORM,
  name: plan.name || "",
  short_description: plan.short_description || "",
  description: plan.description || "",
  price: plan.price ?? "",
  discount_price: plan.discount_price ?? "",
  currency: plan.currency || "INR",
  billing_type: plan.billing_type || "one_time",
  status: plan.status || "active",
  is_featured: Boolean(plan.is_featured ?? plan.featured),
  access_type: plan.access_type || "full",
  visit_limit: plan.visit_limit ?? "",
  member_capacity: plan.member_capacity ?? 1,
  duration_value: plan.duration_value ?? 1,
  duration_unit: plan.duration_unit || "month",
  benefits: parseList(plan.benefits).length ? parseList(plan.benefits) : parseList(plan.features).length ? parseList(plan.features) : [""],
  offer_title: plan.offer_title || "",
  offer_description: plan.offer_description || "",
  offer_start_at: toDateTimeLocal(plan.offer_start_at),
  offer_end_at: toDateTimeLocal(plan.offer_end_at)
});

const inputCls = "w-full px-4 py-3 bg-slate-50 border border-slate-100 rounded-xl outline-none font-bold text-sm focus:ring-4 focus:ring-indigo-50 transition-all text-slate-900";
const labelCls = "text-[10px] font-black text-slate-400 uppercase tracking-widest ml-1";

/** Live customer-facing preview built from the unsaved form state. */
const PlanPreview = ({ form }) => {
  const previewPlan = useMemo(() => ({
    ...form,
    discount_price: form.discount_price === "" ? null : form.discount_price,
    offer_start_at: fromDateTimeLocal(form.offer_start_at),
    offer_end_at: fromDateTimeLocal(form.offer_end_at),
    duration: `${form.duration_value} ${form.duration_unit}${Number(form.duration_value) === 1 ? "" : "s"}`
  }), [form]);
  const benefits = (form.benefits || []).map((b) => b.trim()).filter(Boolean);
  return (
    <div className="rounded-2xl border border-slate-200 bg-slate-50/60 p-4">
      <p className="mb-3 flex items-center gap-1.5 text-[10px] font-black uppercase tracking-widest text-slate-400">
        <Eye className="h-3.5 w-3.5" /> Customer preview
      </p>
      <div className="rounded-xl bg-white p-4 shadow-sm">
        <div className="flex items-start justify-between gap-2">
          <h4 className="text-sm font-black text-slate-900">{form.name || "Plan name"}</h4>
          {form.is_featured && <Star className="h-4 w-4 fill-amber-400 text-amber-400" />}
        </div>
        {form.short_description && <p className="mt-1 text-xs text-slate-500">{form.short_description}</p>}
        <div className="mt-3">
          <PlanPrice plan={previewPlan} />
          <p className="mt-1 text-[11px] font-bold uppercase tracking-widest text-slate-400">
            / {durationLabel(previewPlan)}
          </p>
        </div>
        {benefits.length > 0 && (
          <ul className="mt-3 space-y-1.5">
            {benefits.slice(0, 4).map((b, i) => (
              <li key={i} className="flex items-center gap-2 text-xs font-semibold text-slate-600">
                <span className="h-1.5 w-1.5 rounded-full bg-emerald-500" />{b}
              </li>
            ))}
            {benefits.length > 4 && <li className="text-[11px] font-bold text-slate-400">+{benefits.length - 4} more</li>}
          </ul>
        )}
        {Number(form.member_capacity) > 1 && (
          <p className="mt-3 text-[11px] font-bold text-indigo-600">Covers up to {form.member_capacity} members</p>
        )}
      </div>
    </div>
  );
};

const PlanEditorModal = ({ plan, scope, onClose, onSaved }) => {
  const isEdit = Boolean(plan?.id);
  const [form, setForm] = useState(() => (plan ? formFromPlan(plan) : EMPTY_FORM));
  const [error, setError] = useState(null);
  const [busy, setBusy] = useState(false);

  const set = (key, value) => setForm((f) => ({ ...f, [key]: value }));
  const setBenefit = (idx, value) => {
    const benefits = [...form.benefits];
    benefits[idx] = value;
    set("benefits", benefits);
  };

  const handleSubmit = async (e) => {
    e.preventDefault();
    const result = validatePlan({
      ...form,
      discount_price: form.discount_price,
      offer_start_at: fromDateTimeLocal(form.offer_start_at),
      offer_end_at: fromDateTimeLocal(form.offer_end_at)
    });
    if (!result.ok) {
      setError(result.error);
      return;
    }
    setBusy(true);
    setError(null);
    try {
      if (isEdit) {
        await planService.update(scope, plan.id, result.value);
      } else {
        await planService.create(scope, result.value);
      }
      onSaved?.();
    } catch (err) {
      setError(err?.message || "Failed to save plan");
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="fixed inset-0 z-[100] flex items-center justify-center p-4 backdrop-blur-md bg-slate-900/40 text-slate-900">
      <Card className="w-full max-w-3xl bg-white rounded-3xl border-0 shadow-3xl relative max-h-[90vh] overflow-y-auto">
        <button onClick={onClose} className="absolute top-6 right-6 z-10 p-3 hover:bg-slate-100 rounded-2xl transition-colors" aria-label="Close">
          <X className="h-5 w-5 text-slate-400" />
        </button>
        <div className="p-8 pb-4">
          <h3 className="text-2xl font-black text-slate-900 tracking-tight">{isEdit ? "Edit Plan" : "Create Custom Plan"}</h3>
          <p className="text-slate-500 font-medium mt-1 text-sm">
            {isEdit ? "Update pricing, offer and benefits — customers see changes after saving." : "Build a membership plan from scratch."}
          </p>
        </div>

        <form onSubmit={handleSubmit} className="p-8 pt-4 space-y-8">
          {error && (
            <div className="rounded-xl bg-rose-50 border border-rose-100 px-4 py-3 text-sm font-semibold text-rose-700">
              {error}
            </div>
          )}

          <div className="grid grid-cols-1 lg:grid-cols-5 gap-8">
            <div className="lg:col-span-3 space-y-6">
              <div className="space-y-2">
                <label className={labelCls}>Plan name</label>
                <input className={inputCls} placeholder="e.g. Monthly Membership" value={form.name} onChange={(e) => set("name", e.target.value)} />
              </div>
              <div className="space-y-2">
                <label className={labelCls}>Short description</label>
                <input className={inputCls} placeholder="One-line summary shown on the card" value={form.short_description} onChange={(e) => set("short_description", e.target.value)} />
              </div>
              <div className="space-y-2">
                <label className={labelCls}>Detailed description</label>
                <textarea rows={3} className={inputCls} placeholder="Full plan details for customers" value={form.description} onChange={(e) => set("description", e.target.value)} />
              </div>

              <div>
                <p className={labelCls + " mb-2"}>Benefits</p>
                <div className="space-y-2">
                  {form.benefits.map((b, idx) => (
                    <div key={idx} className="flex gap-2">
                      <input
                        className="flex-1 px-4 py-3 bg-slate-50 border border-slate-100 rounded-xl outline-none font-bold text-sm focus:ring-4 focus:ring-indigo-50 transition-all text-slate-900"
                        placeholder="e.g. Gym floor access"
                        value={b}
                        onChange={(e) => setBenefit(idx, e.target.value)}
                      />
                      {form.benefits.length > 1 && (
                        <button type="button" onClick={() => set("benefits", form.benefits.filter((_, i) => i !== idx))} className="p-3 text-rose-500 hover:bg-rose-50 rounded-xl transition-colors" aria-label="Remove benefit">
                          <Trash2 className="h-4 w-4" />
                        </button>
                      )}
                    </div>
                  ))}
                </div>
                <button type="button" onClick={() => set("benefits", [...form.benefits, ""])} className="mt-2 text-[10px] font-black text-indigo-600 uppercase tracking-widest hover:text-indigo-700 transition-colors">
                  + Add benefit
                </button>
              </div>

              <div className="rounded-2xl border border-slate-200 p-4 space-y-4">
                <p className="text-[10px] font-black text-slate-400 uppercase tracking-widest">Promotional offer (optional)</p>
                <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                  <div className="space-y-2">
                    <label className={labelCls}>Offer title</label>
                    <input className={inputCls} placeholder="e.g. Diwali Special" value={form.offer_title} onChange={(e) => set("offer_title", e.target.value)} />
                  </div>
                  <div className="space-y-2">
                    <label className={labelCls}>Offer description</label>
                    <input className={inputCls} placeholder="Short offer note" value={form.offer_description} onChange={(e) => set("offer_description", e.target.value)} />
                  </div>
                  <div className="space-y-2">
                    <label className={labelCls}>Offer starts</label>
                    <input type="datetime-local" className={inputCls} value={form.offer_start_at} onChange={(e) => set("offer_start_at", e.target.value)} />
                  </div>
                  <div className="space-y-2">
                    <label className={labelCls}>Offer ends</label>
                    <input type="datetime-local" className={inputCls} value={form.offer_end_at} onChange={(e) => set("offer_end_at", e.target.value)} />
                  </div>
                </div>
                <p className="text-[11px] font-medium text-slate-400">Leave dates empty for an always-on offer. The discounted price applies only inside the window — customers automatically see the original price after expiry.</p>
              </div>
            </div>

            <div className="lg:col-span-2 space-y-6">
              <PlanPreview form={form} />

              <div className="grid grid-cols-2 gap-4">
                <div className="space-y-2">
                  <label className={labelCls}>Original price</label>
                  <input type="number" min="0" step="0.01" className={inputCls} placeholder="1499" value={form.price} onChange={(e) => set("price", e.target.value)} />
                </div>
                <div className="space-y-2">
                  <label className={labelCls}>Discount price</label>
                  <input type="number" min="0" step="0.01" className={inputCls} placeholder="Optional" value={form.discount_price} onChange={(e) => set("discount_price", e.target.value)} />
                </div>
                <div className="space-y-2">
                  <label className={labelCls}>Currency</label>
                  <select className={inputCls} value={form.currency} onChange={(e) => set("currency", e.target.value)}>
                    {CURRENCIES.map((c) => <option key={c} value={c}>{c}</option>)}
                  </select>
                </div>
                <div className="space-y-2">
                  <label className={labelCls}>Billing</label>
                  <select className={inputCls} value={form.billing_type} onChange={(e) => set("billing_type", e.target.value)}>
                    {BILLING_TYPES.map((b) => <option key={b} value={b}>{b === "one_time" ? "One-time" : "Recurring"}</option>)}
                  </select>
                </div>
              </div>

              <div className="grid grid-cols-3 gap-4">
                <div className="space-y-2">
                  <label className={labelCls}>Duration</label>
                  <input type="number" min="1" className={inputCls} value={form.duration_value} onChange={(e) => set("duration_value", e.target.value)} />
                </div>
                <div className="space-y-2 col-span-2">
                  <label className={labelCls}>Unit</label>
                  <select className={inputCls} value={form.duration_unit} onChange={(e) => set("duration_unit", e.target.value)}>
                    {DURATION_UNITS.map((u) => <option key={u} value={u}>{u}{Number(form.duration_value) === 1 ? "" : "s"}</option>)}
                  </select>
                </div>
              </div>

              <div className="grid grid-cols-2 gap-4">
                <div className="space-y-2">
                  <label className={labelCls}>Access type</label>
                  <select className={inputCls} value={form.access_type} onChange={(e) => set("access_type", e.target.value)}>
                    {ACCESS_TYPES.map((a) => <option key={a} value={a}>{a === "off_peak" ? "Off-peak" : a[0].toUpperCase() + a.slice(1)}</option>)}
                  </select>
                </div>
                <div className="space-y-2">
                  <label className={labelCls}>Status</label>
                  <select className={inputCls} value={form.status} onChange={(e) => set("status", e.target.value)}>
                    {PLAN_STATUSES.map((s) => <option key={s} value={s}>{s[0].toUpperCase() + s.slice(1)}</option>)}
                  </select>
                </div>
                <div className="space-y-2">
                  <label className={labelCls}>Member capacity</label>
                  <input type="number" min="1" className={inputCls} value={form.member_capacity} onChange={(e) => set("member_capacity", e.target.value)} />
                </div>
                <div className="space-y-2">
                  <label className={labelCls}>Visit limit</label>
                  <input type="number" min="0" className={inputCls} placeholder="Unlimited" value={form.visit_limit} onChange={(e) => set("visit_limit", e.target.value)} />
                </div>
              </div>

              <label className="flex items-center gap-3 rounded-xl border border-slate-200 px-4 py-3 cursor-pointer">
                <input type="checkbox" checked={form.is_featured} onChange={(e) => set("is_featured", e.target.checked)} className="h-4 w-4 accent-indigo-600" />
                <span className="text-sm font-bold text-slate-700">Feature this plan</span>
              </label>
              {Number(form.member_capacity) > 1 && (
                <p className="text-[11px] font-medium text-amber-600">
                  Multi-member plans cannot be purchased as single-member memberships yet — customers will not be able to enroll until linked-member support ships.
                </p>
              )}

              <Button type="submit" variant="primary" className="w-full h-14 rounded-2xl font-black uppercase tracking-widest text-[10px]" loading={busy} icon={Plus}>
                {isEdit ? "Update Plan" : "Create Plan"}
              </Button>
            </div>
          </div>
        </form>
      </Card>
    </div>
  );
};

export default PlanEditorModal;
