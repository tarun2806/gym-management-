import { useCallback, useEffect, useState } from "react";
import { Link } from "react-router-dom";
import MarketingLayout from "./MarketingLayout";

const API_BASE = import.meta.env.VITE_API_BASE_URL ?? (import.meta.env.DEV ? "http://localhost:8090" : "");

function parseFeatures(raw) {
  if (!raw) return { entitlements: [], limits: {} };
  try {
    const parsed = typeof raw === "string" ? JSON.parse(raw) : raw;
    if (Array.isArray(parsed)) return { entitlements: parsed, limits: {} };
    if (parsed && typeof parsed === "object") {
      return {
        entitlements: Array.isArray(parsed.entitlements) ? parsed.entitlements : [],
        limits: parsed,
      };
    }
  } catch {
    // fall through — non-JSON feature text is shown verbatim
  }
  return { entitlements: [], limits: {}, text: typeof raw === "string" ? raw : null };
}

function inr(value) {
  return `₹${Number(value).toLocaleString("en-IN")}`;
}

function annualSavings(plan) {
  const monthly = Number(plan.monthly_price);
  const annual = Number(plan.annual_price);
  if (!Number.isFinite(monthly) || !Number.isFinite(annual) || monthly <= 0) return null;
  const pct = Math.round((1 - annual / (monthly * 12)) * 100);
  return pct > 0 ? pct : null;
}

const LIMIT_LABELS = {
  max_branches: "branches",
  max_active_members: "active members",
  max_staff_accounts: "staff accounts",
};

export default function Pricing() {
  const [plans, setPlans] = useState(null);
  const [error, setError] = useState(false);
  const [interval, setInterval] = useState("annual");

  const load = useCallback(() => {
    setPlans(null);
    setError(false);
    fetch(`${API_BASE}/api/subscription/plans`)
      .then((r) => (r.ok ? r.json() : Promise.reject(new Error(`HTTP ${r.status}`))))
      .then((data) =>
        setPlans(
          [...(Array.isArray(data) ? data : [])].sort(
            (a, b) => Number(a.annual_price ?? Infinity) - Number(b.annual_price ?? Infinity)
          )
        )
      )
      .catch(() => setError(true));
  }, []);

  useEffect(load, [load]);

  return (
    <MarketingLayout>
      <section className="bg-ink-900 text-white">
        <div className="mx-auto max-w-6xl px-4 py-16 sm:px-6">
          <h1 className="font-display text-4xl font-semibold">Pricing</h1>
          <p className="mt-4 max-w-2xl text-slate-300">
            30-day free trial · Monthly &amp; annual billing · INR.
          </p>
        </div>
      </section>
      <section className="mx-auto max-w-6xl px-4 py-16 sm:px-6">
        {!error && plans !== null && plans.length > 0 && (
          <div className="mb-8 inline-flex rounded-xl border border-slate-200 bg-white p-1" role="group" aria-label="Billing interval">
            {[
              ["monthly", "Monthly"],
              ["annual", "Annual"],
            ].map(([value, label]) => (
              <button
                key={value}
                type="button"
                onClick={() => setInterval(value)}
                aria-pressed={interval === value}
                className={`rounded-lg px-4 py-2 text-sm font-semibold ${
                  interval === value ? "bg-brand-700 text-white" : "text-slate-600 hover:text-slate-900"
                }`}
              >
                {label}
              </button>
            ))}
          </div>
        )}
        {error ? (
          <div className="rounded-2xl border border-amber-200 bg-amber-50 p-6 text-sm text-amber-800">
            <p>Live plan pricing is temporarily unavailable.</p>
            <p className="mt-2">
              Please{" "}
              <Link to="/contact" className="font-semibold underline">contact us</Link> for current plans, or{" "}
              <button type="button" onClick={load} className="font-semibold underline">
                try again
              </button>
              .
            </p>
          </div>
        ) : plans === null ? (
          <p className="text-sm text-slate-500">Loading plans…</p>
        ) : plans.length === 0 ? (
          <div className="surface-card p-6 text-sm text-slate-600">
            No published plans yet —{" "}
            <Link to="/contact" className="font-semibold text-brand-700 underline">contact us</Link> to discuss annual pricing.
          </div>
        ) : (
          <div className="grid gap-5 sm:grid-cols-2 lg:grid-cols-3">
            {plans.map((p) => {
              const { entitlements, limits, text } = parseFeatures(p.features);
              const savings = annualSavings(p);
              const price =
                interval === "monthly" ? p.monthly_price : p.annual_price;
              const period = interval === "monthly" ? "/ month" : "/ year";
              return (
                <div key={p.id} className="surface-card flex flex-col p-6">
                  <h2 className="text-xl font-semibold">{p.name}</h2>
                  {p.description && <p className="mt-1 text-sm text-slate-500">{p.description}</p>}
                  <p className="mt-4 font-display text-3xl font-semibold">
                    {price != null ? (
                      <>
                        {inr(price)}
                        <span className="text-sm font-medium text-slate-400"> {period}</span>
                      </>
                    ) : (
                      <span className="text-base font-medium text-slate-500">Contact us for pricing</span>
                    )}
                  </p>
                  <p className="mt-1 text-xs text-slate-400">
                    {p.currency} · {interval === "monthly" ? "monthly billing" : "annual billing"}
                    {interval === "annual" && savings != null && (
                      <span className="ml-2 font-semibold text-brand-700">Save {savings}%</span>
                    )}
                  </p>
                  {interval === "annual" && p.monthly_price != null && (
                    <p className="mt-1 text-xs text-slate-400">
                      or {inr(p.monthly_price)}/month billed monthly
                    </p>
                  )}
                  {entitlements.length > 0 && (
                    <ul className="mt-4 space-y-1.5 text-sm text-slate-600">
                      {entitlements.map((f) => (
                        <li key={f} className="flex items-start gap-2">
                          <span className="mt-0.5 text-brand-700">✓</span>
                          <span>{f}</span>
                        </li>
                      ))}
                    </ul>
                  )}
                  {text && <p className="mt-3 text-sm text-slate-600">{text}</p>}
                  {Object.keys(limits).length > 0 && (
                    <p className="mt-3 text-xs text-slate-400">
                      Up to{" "}
                      {Object.entries(LIMIT_LABELS)
                        .filter(([k]) => limits[k] != null)
                        .map(([k, label]) => `${limits[k]} ${label}`)
                        .join(" · ")}
                    </p>
                  )}
                  <div className="mt-auto pt-6">
                    <Link
                      to="/contact"
                      className="inline-flex rounded-xl bg-brand-700 px-4 py-2.5 text-sm font-semibold text-white hover:bg-brand-600"
                    >
                      Request Gym Activation
                    </Link>
                  </div>
                </div>
              );
            })}
          </div>
        )}
        <div className="mt-10 rounded-2xl bg-slate-50 p-6 text-sm text-slate-600">
          <p className="font-semibold text-slate-900">How to get started</p>
          <p className="mt-2">
            Gym owner registration requires a valid vendor-issued activation key.{" "}
            <Link to="/contact" className="font-semibold text-brand-700 underline">Contact us</Link> to request one, or{" "}
            <Link to="/login" className="font-semibold text-brand-700 underline">sign in</Link> if you already have an account.
          </p>
        </div>
      </section>
    </MarketingLayout>
  );
}
