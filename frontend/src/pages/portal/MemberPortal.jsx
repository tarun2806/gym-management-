import { useEffect, useRef, useState } from "react";
import { useAuth } from "../../contexts/AuthContext";
import { useOrganization } from "../../contexts/OrganizationContext";
import { memberPortalService, planService } from "../../lib/services";
import { ApiError } from "../../lib/api";
import { parseList, durationLabel } from "../../lib/planPricing";
import PlanPrice from "../../components/plans/PlanPrice";

const Field = ({ label, value }) => (
  <div className="surface-card flex h-full min-w-0 flex-col p-5">
    <p className="label-caps">{label}</p>
    <p className="mt-1.5 break-words text-base font-semibold leading-snug text-slate-900">{value || "—"}</p>
  </div>
);

const Stat = ({ label, value }) => (
  <div className="surface-card flex h-full min-w-0 items-center justify-between gap-4 p-5">
    <div className="min-w-0">
      <p className="label-caps">{label}</p>
      <p className="mt-1.5 truncate text-2xl font-bold text-slate-900">{value ?? "—"}</p>
    </div>
  </div>
);

const Section = ({ title, children }) => (
  <div className="surface-card flex h-full min-w-0 flex-col">
    <div className="border-b border-slate-100 px-5 py-3.5">
      <h2 className="text-sm font-semibold text-slate-900">{title}</h2>
    </div>
    <div className="flex-1 p-5">{children}</div>
  </div>
);

const Empty = ({ text }) => <p className="py-2 text-sm text-slate-400">{text}</p>;

// Turn raw fetch/API failures into messages that distinguish an unreachable
// backend from auth and HTTP errors — "Failed to fetch" alone told the user
// nothing during the Render cold-start outage.
const describeError = (e) => {
  if (e instanceof ApiError) {
    if (e.status === 0) return e.message;
    if (e.status === 401) return "Your session has expired. Please sign in again.";
    if (e.status === 403) return "This account does not have member-portal access.";
    if (e.status === 404 || /no linked/i.test(e.message || "")) {
      return "No gym membership is linked to your account yet. Ask your gym for an invitation token.";
    }
    if (e.status >= 500) return "The GymPro server ran into a problem. Please try again later.";
    return e.message || "Something went wrong.";
  }
  return e?.message || "Something went wrong.";
};

export default function MemberPortal() {
  const { user } = useAuth();
  const { currentOrganization, currentBranch } = useOrganization();
  const [member, setMember] = useState(null);
  const [attendance, setAttendance] = useState(null);
  const [payments, setPayments] = useState(null);
  const [invoices, setInvoices] = useState(null);
  const [workouts, setWorkouts] = useState(null);
  const [diets, setDiets] = useState(null);
  const [classes, setClasses] = useState(null);
  const [bookings, setBookings] = useState(null);
  const [plans, setPlans] = useState(null);
  const [membership, setMembership] = useState(null);
  const [buying, setBuying] = useState(null);
  const [payMethod, setPayMethod] = useState("upi");
  const [bookingBusy, setBookingBusy] = useState(null);
  const [bookingMsg, setBookingMsg] = useState(null);
  // One idempotency key per plan, reused across retries of the same purchase
  // intent so the server collapses accidental duplicates; cleared on success.
  const purchaseKeys = useRef({});
  const [error, setError] = useState(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    let cancelled = false;
    (async () => {
      try {
        const m = await memberPortalService.member();
        if (cancelled) return;
        setMember(m);
        const scope = currentOrganization?.id ? { orgId: currentOrganization.id } : undefined;
        const [att, pay, inv, wo, di, cl, bk, pl, mem] = await Promise.allSettled([
          memberPortalService.attendance(0),
          memberPortalService.payments(0),
          memberPortalService.invoices(),
          memberPortalService.workoutPlans(),
          memberPortalService.dietPlans(),
          memberPortalService.classes(),
          memberPortalService.classBookings(),
          planService.catalog(scope),
          memberPortalService.membership()
        ]);
        if (cancelled) return;
        if (att.status === "fulfilled") setAttendance(att.value);
        if (pay.status === "fulfilled") setPayments(pay.value);
        if (inv.status === "fulfilled") setInvoices(inv.value);
        if (wo.status === "fulfilled") setWorkouts(wo.value);
        if (di.status === "fulfilled") setDiets(di.value);
        if (cl.status === "fulfilled") setClasses(cl.value);
        if (bk.status === "fulfilled") setBookings(bk.value);
        if (pl.status === "fulfilled") setPlans(pl.value);
        if (mem.status === "fulfilled") setMembership(mem.value);
      } catch (e) {
        if (!cancelled) setError(describeError(e));
      } finally {
        if (!cancelled) setLoading(false);
      }
    })();
    return () => { cancelled = true; };
    // user.id in deps: account switch must refetch — never show the previous
    // account's member data.
  }, [user?.id, currentOrganization?.id]);

  if (loading) {
    return <div className="flex h-[40vh] items-center justify-center">
      <div className="h-10 w-10 animate-spin rounded-full border-4 border-slate-900 border-t-transparent" />
    </div>;
  }

  const bookClass = async (classId) => {
    setBookingBusy(classId);
    setBookingMsg(null);
    try {
      await memberPortalService.bookClass(classId);
      const [cl, bk] = await Promise.all([memberPortalService.classes(), memberPortalService.classBookings()]);
      setClasses(cl); setBookings(bk);
      setBookingMsg({ ok: true, text: "Booked!" });
    } catch (e) {
      setBookingMsg({ ok: false, text: describeError(e) });
    } finally {
      setBookingBusy(null);
    }
  };
  const cancelBooking = async (bookingId) => {
    setBookingBusy(bookingId);
    setBookingMsg(null);
    try {
      await memberPortalService.cancelBooking(bookingId);
      setBookings(await memberPortalService.classBookings());
      setClasses(await memberPortalService.classes());
      setBookingMsg({ ok: true, text: "Booking cancelled." });
    } catch (e) {
      setBookingMsg({ ok: false, text: describeError(e) });
    } finally {
      setBookingBusy(null);
    }
  };

  const suspended = membership?.account_status === "SUSPENDED";

  const buyPlan = async (planId) => {
    if (!purchaseKeys.current[planId]) purchaseKeys.current[planId] = crypto.randomUUID();
    setBuying(planId);
    setBookingMsg(null);
    try {
      const res = await memberPortalService.purchase({
        plan_id: planId,
        payment_method: payMethod,
        idempotency_key: purchaseKeys.current[planId]
      });
      delete purchaseKeys.current[planId];
      setBookingMsg({ ok: true, text: `Payment request recorded (${res.amount != null ? `₹${res.amount}` : ""}). Complete payment at the front desk — your membership activates once the gym verifies it.` });
      const pay = await memberPortalService.payments(0);
      setPayments(pay);
    } catch (e) {
      setBookingMsg({ ok: false, text: describeError(e) });
    } finally {
      setBuying(null);
    }
  };

  const attItems = attendance?.items ?? [];
  const thisMonth = attItems.filter((a) => {
    const d = a.check_in ? new Date(a.check_in) : null;
    const now = new Date();
    return d && d.getMonth() === now.getMonth() && d.getFullYear() === now.getFullYear();
  }).length;

  return (
    <div className="space-y-6 pb-12 animate-in fade-in duration-500">
      <div>
        <h1 className="page-title">Member Portal</h1>
        <p className="page-subtitle break-words">
          {currentOrganization?.name ?? "Your gym"}
          {currentBranch?.name ? ` — ${currentBranch.name}` : ""}
        </p>
      </div>
      {error && <div className="rounded-lg bg-red-50 p-4 text-red-700">
        {error}
      </div>}
      {suspended && (
        <div className="rounded-xl border border-amber-200 bg-amber-50 p-4">
          <p className="text-sm font-bold text-amber-800">Account suspended</p>
          <p className="mt-1 text-sm text-amber-700">
            {membership?.suspension_reason ? `${membership.suspension_reason}. ` : ""}
            Gym features are paused. Renew a membership below to restore access — your history and payments are safe.
          </p>
        </div>
      )}
      {member && (
        <>
          <div className="grid grid-cols-1 gap-4 sm:grid-cols-2 lg:grid-cols-3 2xl:grid-cols-4">
            <Field label="Name" value={member.name} />
            <Field label="Membership" value={member.membership_type} />
            <Field label="Plan" value={member.plan_name || membership?.subscription?.plan_name} />
            <Field label="Status" value={membership?.account_status === "SUSPENDED" ? "Suspended" : member.status} />
            <Field label="Membership valid until" value={membership?.expiry_date || member.expiry_date} />
            <Field label="Start date" value={member.start_date} />
            <Field label="Expiry date" value={member.expiry_date} />
            <Field label="Phone" value={member.phone} />
            <Field label="Email" value={member.email || user?.email} />
            <Field label="Trainer" value={member.trainer_name ? `${member.trainer_name}${member.trainer_specialization ? ` — ${member.trainer_specialization}` : ""}` : ""} />
          </div>

          <div className="grid grid-cols-1 gap-4 sm:grid-cols-3">
            <Stat label="Visits this month" value={attendance ? thisMonth : "—"} />
            <Stat label="Total visits" value={attendance ? attendance.total ?? attItems.length : "—"} />
            <Stat label="Outstanding invoices" value={invoices ? invoices.filter((i) => i.status !== "paid").length : "—"} />
          </div>

          <Section title="Membership Plans">
            <div className="mb-4 flex flex-wrap items-center gap-3">
              <label className="text-[10px] font-bold uppercase tracking-widest text-slate-400" htmlFor="pay-method">Pay via</label>
              <select
                id="pay-method"
                value={payMethod}
                onChange={(e) => setPayMethod(e.target.value)}
                className="rounded-lg border border-slate-200 bg-white px-3 py-1.5 text-xs font-bold text-slate-700"
              >
                <option value="upi">UPI / QR</option>
                <option value="cash">Cash</option>
                <option value="other">Other</option>
              </select>
              <span className="text-[10px] font-semibold text-slate-400">A pending payment is recorded — the gym verifies it before your membership activates.</span>
            </div>
            {!plans ? <Empty text="Plans unavailable." /> : plans.length === 0 ? <Empty text="No plans published yet — ask the front desk to publish a plan, or pay at the desk directly." /> : (
              <div className="grid gap-4 sm:grid-cols-2">
                {plans.map((p) => {
                  const benefits = parseList(p.benefits).length ? parseList(p.benefits) : parseList(p.features);
                  return (
                    <div key={p.id} className="min-w-0 rounded-xl border border-slate-200 p-4">
                      <div className="flex items-start justify-between gap-2">
                        <p className="break-words font-semibold text-slate-900">{p.name}</p>
                        {p.is_featured && <span className="shrink-0 rounded-full bg-amber-100 px-2 py-0.5 text-[9px] font-bold uppercase tracking-widest text-amber-700">Featured</span>}
                      </div>
                      {p.short_description && <p className="mt-1 break-words text-sm text-slate-500">{p.short_description}</p>}
                      <div className="mt-3">
                        <PlanPrice plan={p} size="lg" />
                        <p className="mt-1 text-[10px] font-bold uppercase tracking-widest text-slate-400">/ {durationLabel(p)}</p>
                      </div>
                      {benefits.length > 0 && (
                        <ul className="mt-3 space-y-1">
                          {benefits.slice(0, 4).map((b, i) => (
                            <li key={i} className="flex items-center gap-2 text-xs font-semibold text-slate-600">
                              <span className="h-1.5 w-1.5 shrink-0 rounded-full bg-emerald-500" />{b}
                            </li>
                          ))}
                          {benefits.length > 4 && <li className="text-[10px] font-bold text-slate-400">+{benefits.length - 4} more</li>}
                        </ul>
                      )}
                      {(p.offerActive ?? p.offer_active) && (p.offer_end_at || p.offer_start_at) && (
                        <p className="mt-3 text-[11px] font-semibold text-indigo-600">
                          Offer valid{p.offer_end_at ? ` until ${new Date(p.offer_end_at).toLocaleDateString("en-IN")}` : ""}
                        </p>
                      )}
                      {!(p.member_capacity > 1) && (
                        <button
                          onClick={() => buyPlan(p.id)}
                          disabled={buying === p.id}
                          className="mt-3 w-full rounded-lg bg-slate-900 px-3 py-2 text-xs font-bold text-white hover:bg-slate-700 disabled:opacity-40"
                        >
                          {buying === p.id ? "Recording…" : "Pay at front desk"}
                        </button>
                      )}
                      {(p.member_capacity > 1) && (
                        <p className="mt-3 text-[11px] font-semibold text-slate-400">Enquire at the front desk for couple/family enrollment.</p>
                      )}
                    </div>
                  );
                })}
              </div>
            )}
          </Section>

          <Section title="Recent Attendance">
            {!attendance ? <Empty text="Attendance unavailable." /> : attItems.length === 0 ? <Empty text="No attendance records yet." /> : (
              <ul className="divide-y divide-slate-100 text-sm">
                {attItems.slice(0, 10).map((a) => (
                  <li key={a.id} className="flex flex-wrap items-baseline justify-between gap-x-4 gap-y-1 py-2.5">
                    <span className="min-w-0 break-words font-medium text-slate-700">{a.check_in ? new Date(a.check_in).toLocaleString("en-IN") : "—"}</span>
                    <span className="shrink-0 text-slate-500">{a.check_out ? `out ${new Date(a.check_out).toLocaleTimeString("en-IN")}` : "checked in"} · {a.status}</span>
                  </li>
                ))}
              </ul>
            )}
          </Section>

          {!suspended && <div className="grid gap-6 lg:grid-cols-2">
            <Section title="Workout Plan">
              {!workouts ? <Empty text="Workout plans unavailable." /> : workouts.length === 0 ? <Empty text="No workout plan assigned yet." /> : workouts.map((w) => (
                <div key={w.id} className="mb-3 min-w-0 last:mb-0">
                  <p className="break-words font-semibold text-slate-900">{w.name || "Workout plan"}</p>
                  {w.objective && <p className="break-words text-sm text-slate-500">{w.objective}</p>}
                  <p className="text-xs text-slate-400">
                    {[w.level, w.weeks ? `${w.weeks} weeks` : null, w.days_per_week ? `${w.days_per_week} days/week` : null].filter(Boolean).join(" · ")}
                  </p>
                </div>
              ))}
            </Section>
            <Section title="Diet Plan">
              {!diets ? <Empty text="Diet plans unavailable." /> : diets.length === 0 ? <Empty text="No diet plan assigned yet." /> : diets.map((d) => (
                <div key={d.id} className="mb-3 min-w-0 last:mb-0">
                  <p className="break-words font-semibold text-slate-900">{d.date || "Diet plan"}</p>
                  {d.description && <p className="break-words text-sm text-slate-500">{d.description}</p>}
                  <p className="text-xs text-gray-400">
                    {[d.calories ? `${d.calories} kcal` : null, d.diet_preference, d.goals].filter(Boolean).join(" · ")}
                  </p>
                </div>
              ))}
            </Section>
          </div>}

          {bookingMsg && <div className={`rounded-lg p-3 text-sm font-semibold ${bookingMsg.ok ? "bg-emerald-50 text-emerald-700" : "bg-red-50 text-red-700"}`}>{bookingMsg.text}</div>}

          {!suspended && <div className="grid gap-6 lg:grid-cols-2">
            <Section title="My Bookings">
              {!bookings ? <Empty text="Bookings unavailable." /> : bookings.length === 0 ? <Empty text="No class bookings yet." /> : (
                <ul className="divide-y divide-slate-100 text-sm">
                  {bookings.map((b) => (
                    <li key={b.id} className="flex items-center justify-between gap-3 py-2.5">
                      <div className="min-w-0">
                        <p className="break-words font-semibold text-slate-900">{b.class_name || "Class"}</p>
                        <p className="break-words text-xs text-slate-400">
                          {[b.schedule_time, b.instructor, b.booked_date].filter(Boolean).join(" · ")}
                        </p>
                      </div>
                      {b.status === "booked" && <button
                        onClick={() => cancelBooking(b.id)}
                        disabled={bookingBusy === b.id}
                        className="shrink-0 rounded-lg border border-red-200 px-3 py-1.5 text-xs font-bold text-red-600 hover:bg-red-50 disabled:opacity-40"
                      >Cancel</button>}
                      {b.status !== "booked" && <span className="shrink-0 text-xs text-slate-400">{b.status}</span>}
                    </li>
                  ))}
                </ul>
              )}
            </Section>
            <Section title="Book a Class">
              {!classes ? <Empty text="Class schedule unavailable." /> : classes.length === 0 ? <Empty text="No classes scheduled." /> : (
                <ul className="divide-y divide-slate-100 text-sm">
                  {classes.map((c) => {
                    const booked = bookings?.some((b) => b.class_id === c.id && b.status === "booked");
                    const full = c.capacity > 0 && (c.enrolled ?? 0) >= c.capacity;
                    return <li key={c.id} className="flex items-center justify-between gap-3 py-2.5">
                      <div className="min-w-0">
                        <p className="break-words font-semibold text-slate-900">{c.name}</p>
                        <p className="break-words text-xs text-slate-400">
                          {[c.schedule_time, c.instructor, c.room].filter(Boolean).join(" · ")}
                          {c.capacity > 0 ? ` · ${c.enrolled ?? 0}/${c.capacity}` : ""}
                        </p>
                      </div>
                      {booked ? <span className="shrink-0 text-xs font-bold text-emerald-600">Booked</span> : <button
                        onClick={() => bookClass(c.id)}
                        disabled={bookingBusy === c.id || full}
                        className="shrink-0 rounded-lg bg-slate-900 px-3 py-1.5 text-xs font-bold text-white hover:bg-slate-700 disabled:opacity-40"
                      >{full ? "Full" : "Book"}</button>}
                    </li>;
                  })}
                </ul>
              )}
            </Section>
          </div>}

          <div className="grid gap-6 lg:grid-cols-2">
            <Section title="Payments">
              {!payments ? <Empty text="Payments unavailable." /> : payments.items?.length === 0 ? <Empty text="No payments yet." /> : (
                <ul className="divide-y divide-slate-100 text-sm">
                  {payments.items.map((p) => (
                    <li key={p.id} className="flex flex-wrap items-baseline justify-between gap-x-4 gap-y-1 py-2.5">
                      <span className="min-w-0 break-words font-medium text-slate-700">{p.plan_name || p.type || "Payment"}</span>
                      <span className="shrink-0 font-semibold text-slate-900">
                        {p.amount != null ? `${p.amount} · ` : ""}{p.status}
                      </span>
                    </li>
                  ))}
                </ul>
              )}
            </Section>

            <Section title="Invoices">
              {!invoices ? <Empty text="Invoices unavailable." /> : invoices.length === 0 ? <Empty text="No invoices yet." /> : (
                <ul className="divide-y divide-slate-100 text-sm">
                  {invoices.map((i) => (
                    <li key={i.id} className="flex flex-wrap items-baseline justify-between gap-x-4 gap-y-1 py-2.5">
                      <span className="min-w-0 break-words font-medium text-slate-700">{i.invoice_number || "Invoice"}</span>
                      <span className="shrink-0 text-slate-500">
                        {i.amount != null ? `${i.amount} · ` : ""}{i.status}
                        {i.due_date ? ` · due ${i.due_date}` : ""}
                      </span>
                    </li>
                  ))}
                </ul>
              )}
            </Section>
          </div>
        </>
      )}
    </div>
  );
}
