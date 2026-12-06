import { useEffect, useState } from "react";
import { useOrganization } from "../../contexts/OrganizationContext";
import { trainerPortalService } from "../../lib/services";
import { ApiError } from "../../lib/api";
import { PageHeader, StatCard } from "../../components/ui";
import { Dumbbell, Users, ClipboardList, CalendarClock, CalendarDays } from "lucide-react";

const Field = ({ label, value }) => (
  <div className="surface-card flex h-full min-w-0 flex-col p-5">
    <p className="label-caps">{label}</p>
    <p className="mt-1.5 break-words text-base font-semibold leading-snug text-slate-900">{value || "—"}</p>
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

const describeError = (e) => {
  if (e instanceof ApiError) {
    if (e.status === 0) return e.message;
    if (e.status === 401) return "Your session has expired. Please sign in again.";
    if (e.status === 403) return "This account does not have trainer-portal access.";
    if (e.status === 404 || /no linked/i.test(e.message || "")) {
      return "No trainer profile is linked to your account in this organization yet. Ask your gym administrator to link your trainer record.";
    }
    if (e.status >= 500) return "The GymPro server ran into a problem. Please try again later.";
    return e.message || "Something went wrong.";
  }
  return e?.message || "Something went wrong.";
};

const memberName = (clients, id) => clients.find((c) => c.id === id)?.name || "Member";

export default function TrainerPortal() {
  const { currentOrganization, currentBranch, isLoading: orgLoading } = useOrganization();
  const orgId = currentOrganization?.id ?? null;
  const [profile, setProfile] = useState(null);
  const [clients, setClients] = useState(null);
  const [plans, setPlans] = useState(null);
  const [sessions, setSessions] = useState(null);
  const [classes, setClasses] = useState(null);
  const [error, setError] = useState(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    if (orgLoading) return;
    let cancelled = false;
    (async () => {
      setLoading(true);
      setError(null);
      try {
        if (!orgId) {
          setProfile(null); setClients([]); setPlans({ workout_plans: [], diet_plans: [] });
          setSessions([]); setClasses([]);
          return;
        }
        const scope = { orgId };
        // Self-heal: a trainer whose invite redeemed before profile linkage
        // existed gets one claim attempt (verified-email match, unlinked
        // profile only) before we surface the not-linked state.
        const prof = await trainerPortalService.profile(scope).catch(async (e) => {
          if (e instanceof ApiError && e.status === 404) {
            await trainerPortalService.claim(scope).catch(() => null);
            return trainerPortalService.profile(scope);
          }
          throw e;
        });
        const [cli, pl, se, cl] = await Promise.allSettled([
          trainerPortalService.clients(scope),
          trainerPortalService.plans(scope),
          trainerPortalService.sessions(scope),
          trainerPortalService.classes(scope)
        ]);
        if (cancelled) return;
        setProfile(prof);
        setClients(cli.status === "fulfilled" ? cli.value : []);
        setPlans(pl.status === "fulfilled" ? pl.value : { workout_plans: [], diet_plans: [] });
        setSessions(se.status === "fulfilled" ? se.value : []);
        setClasses(cl.status === "fulfilled" ? cl.value : []);
      } catch (e) {
        if (!cancelled) {
          setProfile(null);
          setError(describeError(e));
        }
      } finally {
        if (!cancelled) setLoading(false);
      }
    })();
    return () => { cancelled = true; };
  }, [orgLoading, orgId, currentBranch?.id]);

  if (loading || orgLoading) {
    return <div className="flex h-[60vh] items-center justify-center">
      <div className="h-10 w-10 animate-spin rounded-full border-4 border-slate-900 border-t-transparent" />
    </div>;
  }

  if (error) {
    return <div className="mx-auto max-w-lg p-6">
      <div className="surface-card p-8 text-center">
        <Dumbbell className="mx-auto h-10 w-10 text-slate-300" />
        <h2 className="mt-4 text-lg font-semibold text-slate-900">Trainer profile unavailable</h2>
        <p className="mt-2 text-sm text-slate-500">{error}</p>
      </div>
    </div>;
  }

  const upcoming = (sessions || []).filter((s) => s.status === "scheduled");
  const clientList = clients || [];

  return (
    <div className="space-y-6">
      <PageHeader
        title={`Welcome, ${profile?.name || "Trainer"}`}
        subtitle={`${profile?.organization_name || currentOrganization?.name || ""}${profile?.branch_name ? ` · ${profile.branch_name}` : ""}`}
      />

      <div className="grid grid-cols-2 gap-4 lg:grid-cols-4">
        <StatCard label="My clients" value={clientList.length} icon={Users} />
        <StatCard label="Workout plans" value={(plans?.workout_plans || []).length} icon={ClipboardList} />
        <StatCard label="Upcoming sessions" value={upcoming.length} icon={CalendarClock} />
        <StatCard label="Classes" value={(classes || []).length} icon={CalendarDays} />
      </div>

      <div className="grid grid-cols-1 gap-6 lg:grid-cols-2">
        <Section title="My profile">
          <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
            <Field label="Name" value={profile?.name} />
            <Field label="Role" value={profile?.org_role ? profile.org_role.replaceAll("_", " ") : "Trainer"} />
            <Field label="Specialization" value={profile?.specialization} />
            <Field label="Experience" value={profile?.experience} />
            <Field label="Email" value={profile?.email} />
            <Field label="Phone" value={profile?.phone} />
            <Field label="Branch" value={profile?.branch_name} />
            <Field label="Status" value={profile?.status} />
          </div>
        </Section>

        <Section title="Assigned clients">
          {clientList.length === 0 ? <Empty text="No members are assigned to you yet." /> : (
            <div className="divide-y divide-slate-100">
              {clientList.map((c) => (
                <div key={c.id} className="flex items-center justify-between gap-4 py-3 first:pt-0 last:pb-0">
                  <div className="min-w-0">
                    <p className="truncate text-sm font-semibold text-slate-900">{c.name}</p>
                    <p className="truncate text-xs text-slate-500">{c.plan_name || c.membership_type || "—"}</p>
                  </div>
                  <span className="shrink-0 text-xs font-medium text-slate-500">{c.status || ""}</span>
                </div>
              ))}
            </div>
          )}
        </Section>

        <Section title="Workout plans">
          {(plans?.workout_plans || []).length === 0 ? <Empty text="No workout plans assigned to you." /> : (
            <div className="divide-y divide-slate-100">
              {(plans.workout_plans).map((p) => (
                <div key={p.id} className="py-3 first:pt-0 last:pb-0">
                  <p className="text-sm font-semibold text-slate-900">{p.name}</p>
                  <p className="text-xs text-slate-500">
                    {memberName(clientList, p.member_id)}{p.level ? ` · ${p.level}` : ""}{p.weeks ? ` · ${p.weeks}w` : ""}
                  </p>
                </div>
              ))}
            </div>
          )}
        </Section>

        <Section title="Diet plans">
          {(plans?.diet_plans || []).length === 0 ? <Empty text="No diet plans for your clients." /> : (
            <div className="divide-y divide-slate-100">
              {(plans.diet_plans).map((p) => (
                <div key={p.id} className="py-3 first:pt-0 last:pb-0">
                  <p className="text-sm font-semibold text-slate-900">{memberName(clientList, p.member_id)}</p>
                  <p className="text-xs text-slate-500">
                    {p.date || ""}{p.calories ? ` · ${p.calories} kcal` : ""}{p.goals ? ` · ${p.goals}` : ""}
                  </p>
                </div>
              ))}
            </div>
          )}
        </Section>

        <Section title="Personal training sessions">
          {(sessions || []).length === 0 ? <Empty text="No sessions scheduled." /> : (
            <div className="divide-y divide-slate-100">
              {sessions.map((s) => (
                <div key={s.id} className="flex items-center justify-between gap-4 py-3 first:pt-0 last:pb-0">
                  <div className="min-w-0">
                    <p className="truncate text-sm font-semibold text-slate-900">{memberName(clientList, s.member_id)}</p>
                    <p className="text-xs text-slate-500">{s.scheduled_date || ""}{s.scheduled_time ? ` · ${s.scheduled_time}` : ""}</p>
                  </div>
                  <span className="shrink-0 rounded-full bg-slate-100 px-2 py-0.5 text-[10px] font-bold uppercase tracking-widest text-slate-600">{s.status}</span>
                </div>
              ))}
            </div>
          )}
        </Section>

        <Section title="Classes">
          {(classes || []).length === 0 ? <Empty text="No classes assigned to you." /> : (
            <div className="divide-y divide-slate-100">
              {classes.map((c) => (
                <div key={c.id} className="py-3 first:pt-0 last:pb-0">
                  <p className="text-sm font-semibold text-slate-900">{c.name}</p>
                  <p className="text-xs text-slate-500">
                    {c.schedule_time || ""}{c.enrolled != null && c.capacity != null ? ` · ${c.enrolled}/${c.capacity}` : ""}
                  </p>
                </div>
              ))}
            </div>
          )}
        </Section>
      </div>
    </div>
  );
}
