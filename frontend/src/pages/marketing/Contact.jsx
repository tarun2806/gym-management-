import { useState } from "react";
import { Link } from "react-router-dom";
import MarketingLayout from "./MarketingLayout";
import { api, ApiError } from "../../lib/api";

const EMAIL_RE = /^[^@\s]{1,64}@[^@\s]{1,190}\.[^@\s]{2,}$/;
const PHONE_RE = /^[+()\-\s\d]{7,20}$/;

const REQUEST_TYPES = [
  { value: "DEMO", label: "Request a GymPro demo", hint: "See the platform in action before committing." },
  { value: "OWNER_ACCOUNT", label: "Gym owner account", hint: "I want to run my own gym on GymPro." },
  { value: "EXISTING_GYM", label: "Access to an existing gym", hint: "My gym already uses GymPro — I need an account or role." },
];

const initialForm = {
  request_type: "DEMO",
  full_name: "",
  organization_name: "",
  email: "",
  phone: "",
  city: "",
  branch_count: "1",
  message: "",
};

function validate(form) {
  const errs = {};
  if (!form.full_name.trim()) errs.full_name = "Full name is required";
  if (!form.organization_name.trim()) errs.organization_name = "Gym / organization name is required";
  const email = form.email.trim().toLowerCase();
  if (!email) errs.email = "Business email is required";
  else if (!EMAIL_RE.test(email)) errs.email = "Enter a valid email address";
  const phone = form.phone.trim();
  if (!phone) errs.phone = "Mobile number is required";
  else if (!PHONE_RE.test(phone) || phone.replace(/\D/g, "").length < 7 || phone.replace(/\D/g, "").length > 15)
    errs.phone = "Enter a valid mobile number";
  if (!form.city.trim()) errs.city = "City is required";
  const branches = Number.parseInt(form.branch_count, 10);
  if (!Number.isInteger(branches) || branches < 1 || branches > 50)
    errs.branch_count = "Number of branches must be between 1 and 50";
  if (form.message.length > 2000) errs.message = "Message is too long (max 2000 characters)";
  return errs;
}

const field =
  "mt-1 w-full rounded-xl border border-slate-300 bg-white px-3 py-2.5 text-sm focus:border-brand-600 focus:outline-none focus:ring-2 focus:ring-brand-600/20";

export default function Contact() {
  const [form, setForm] = useState(initialForm);
  const [errors, setErrors] = useState({});
  const [submitError, setSubmitError] = useState(null);
  const [submitting, setSubmitting] = useState(false);
  const [sent, setSent] = useState(false);

  const set = (k) => (e) => {
    setForm({ ...form, [k]: e.target.value });
    if (errors[k]) setErrors({ ...errors, [k]: undefined });
  };

  const submit = async (e) => {
    e.preventDefault();
    const errs = validate(form);
    setErrors(errs);
    setSubmitError(null);
    if (Object.keys(errs).length) return;
    setSubmitting(true);
    try {
      await api("/api/onboarding-requests", {
        method: "POST",
        body: {
          full_name: form.full_name.trim(),
          organization_name: form.organization_name.trim(),
          email: form.email.trim().toLowerCase(),
          phone: form.phone.trim(),
          city: form.city.trim(),
          branch_count: Number.parseInt(form.branch_count, 10),
          request_type: form.request_type,
          message: form.message.trim() || null,
          kind: "ENQUIRY",
        },
      });
      // Success and duplicate share the same privacy-safe acknowledgement.
      setSent(true);
    } catch (err) {
      if (err instanceof ApiError && err.status === 429) {
        setSubmitError("Too many requests. Please wait a while before submitting again.");
      } else if (err instanceof ApiError && err.status === 400) {
        setSubmitError(err.message || "Please check the form and try again.");
      } else {
        setSubmitError("Something went wrong. Please try again in a moment.");
      }
    } finally {
      setSubmitting(false);
    }
  };

  const err = (k) =>
    errors[k] ? (
      <p className="mt-1 text-xs text-red-600" role="alert">
        {errors[k]}
      </p>
    ) : null;

  return (
    <MarketingLayout>
      <section className="bg-ink-900 text-white">
        <div className="mx-auto max-w-6xl px-4 py-16 sm:px-6">
          <h1 className="font-display text-4xl font-semibold">Let&apos;s build a stronger gym business.</h1>
          <p className="mt-4 max-w-2xl text-slate-300">
            Interested in GymPro? Tell us about your gym. Our team will personally contact you to discuss the
            platform, pricing and onboarding.
          </p>
        </div>
      </section>

      <section className="mx-auto max-w-2xl px-4 py-16 sm:px-6">
        {sent ? (
          <div className="rounded-2xl border border-emerald-200 bg-emerald-50 p-6" role="status">
            <p className="font-semibold text-emerald-800">
              Thank you for contacting GymPro! Your enquiry has been received. Our team will personally reach out
              to you.
            </p>
            <p className="mt-3 text-sm text-emerald-700">
              This form does not create an account or activate a subscription — a GymPro representative will review
              your enquiry and contact you to discuss next steps.
            </p>
            <Link to="/" className="mt-4 inline-block text-sm font-semibold text-brand-700 underline">
              Back to home
            </Link>
          </div>
        ) : (
          <>
            <p className="mb-6 text-sm text-slate-600">
              Submitting this form sends an enquiry to the GymPro team only. No account, organization, membership or
              subscription is created, and no activation key is generated.
            </p>
            {submitError && (
              <p className="mb-6 rounded-xl border border-red-200 bg-red-50 p-4 text-sm text-red-700" role="alert">
                {submitError}
              </p>
            )}
            <form onSubmit={submit} noValidate className="space-y-5">
              <fieldset>
                <legend className="text-sm font-semibold">
                  What are you interested in? <span className="text-red-600">*</span>
                </legend>
                <div className="mt-2 space-y-2">
                  {REQUEST_TYPES.map((t) => (
                    <label
                      key={t.value}
                      className={`flex cursor-pointer items-start gap-3 rounded-xl border p-3 transition-colors ${
                        form.request_type === t.value
                          ? "border-brand-600 bg-brand-50"
                          : "border-slate-300 bg-white hover:border-slate-400"
                      }`}
                    >
                      <input
                        type="radio"
                        name="request_type"
                        value={t.value}
                        checked={form.request_type === t.value}
                        onChange={set("request_type")}
                        className="mt-0.5 h-4 w-4 accent-brand-700"
                      />
                      <span>
                        <span className="block text-sm font-semibold text-slate-900">{t.label}</span>
                        <span className="block text-xs text-slate-500">{t.hint}</span>
                      </span>
                    </label>
                  ))}
                </div>
              </fieldset>
              <div>
                <label htmlFor="full_name" className="text-sm font-semibold">
                  Full name <span className="text-red-600">*</span>
                </label>
                <input id="full_name" type="text" autoComplete="name" value={form.full_name} onChange={set("full_name")} className={field} />
                {err("full_name")}
              </div>
              <div>
                <label htmlFor="organization_name" className="text-sm font-semibold">
                  Gym / organization name <span className="text-red-600">*</span>
                </label>
                <input id="organization_name" type="text" autoComplete="organization" value={form.organization_name} onChange={set("organization_name")} className={field} />
                {err("organization_name")}
              </div>
              <div className="grid gap-5 sm:grid-cols-2">
                <div>
                  <label htmlFor="email" className="text-sm font-semibold">
                    Business email <span className="text-red-600">*</span>
                  </label>
                  <input id="email" type="email" autoComplete="email" value={form.email} onChange={set("email")} className={field} />
                  {err("email")}
                </div>
                <div>
                  <label htmlFor="phone" className="text-sm font-semibold">
                    Mobile number <span className="text-red-600">*</span>
                  </label>
                  <input id="phone" type="tel" autoComplete="tel" value={form.phone} onChange={set("phone")} className={field} />
                  {err("phone")}
                </div>
              </div>
              <div className="grid gap-5 sm:grid-cols-2">
                <div>
                  <label htmlFor="city" className="text-sm font-semibold">
                    City <span className="text-red-600">*</span>
                  </label>
                  <input id="city" type="text" autoComplete="address-level2" value={form.city} onChange={set("city")} className={field} />
                  {err("city")}
                </div>
                <div>
                  <label htmlFor="branch_count" className="text-sm font-semibold">
                    Number of branches <span className="text-red-600">*</span>
                  </label>
                  <input id="branch_count" type="number" min="1" max="50" value={form.branch_count} onChange={set("branch_count")} className={field} />
                  {err("branch_count")}
                </div>
              </div>
              <div>
                <label htmlFor="message" className="text-sm font-semibold">
                  Message <span className="text-slate-400 font-normal">(optional)</span>
                </label>
                <textarea id="message" rows={5} maxLength={2000} value={form.message} onChange={set("message")} className={field} />
                {err("message")}
              </div>
              <button
                type="submit"
                disabled={submitting}
                className="rounded-xl bg-brand-700 px-6 py-3 text-sm font-semibold text-white hover:bg-brand-600 disabled:cursor-not-allowed disabled:opacity-60"
              >
                {submitting ? "Sending…" : "Send Enquiry"}
              </button>
            </form>
          </>
        )}
      </section>
    </MarketingLayout>
  );
}
