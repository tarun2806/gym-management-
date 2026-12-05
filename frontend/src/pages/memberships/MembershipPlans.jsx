import { useState, useEffect, useMemo } from "react";
import { Plus, Star, Crown, ArrowRight, Check, Edit, Trash2, ShieldCheck, Power, Users, Download } from "lucide-react";
import { useToast } from "../../components/ui/Toast";
import { useAuth } from "../../contexts/AuthContext";
import { useOrganization } from "../../contexts/OrganizationContext";
import { logAudit } from "../../lib/audit";
import { memberService, planService } from "../../lib/services";
import { parseList, durationLabel } from "../../lib/planPricing";
import PlanEditorModal from "../../components/plans/PlanEditorModal";
import TemplateLibraryModal from "../../components/plans/TemplateLibraryModal";
import PlanPrice from "../../components/plans/PlanPrice";
import { Button, Card } from "../../components/ui";

const STATUS_BADGES = {
  draft: "bg-amber-100 text-amber-700 border-amber-200",
  active: "bg-emerald-100 text-emerald-700 border-emerald-200",
  inactive: "bg-slate-100 text-slate-500 border-slate-200"
};
const FILTERS = ["all", "active", "draft", "inactive"];

const MembershipPlans = () => {
  const { notify } = useToast();
  const { user } = useAuth();
  const { currentOrganization } = useOrganization();
  const [plans, setPlans] = useState([]);
  const [loading, setLoading] = useState(true);
  const [statusFilter, setStatusFilter] = useState("all");
  const [editorPlan, setEditorPlan] = useState(undefined); // undefined=closed, null=create, obj=edit
  const [showTemplates, setShowTemplates] = useState(false);
  const [refById, setRefById] = useState({});
  const [refByName, setRefByName] = useState({});

  const scope = useMemo(() => (currentOrganization ? { orgId: currentOrganization.id } : null), [currentOrganization]);

  const fetchPlans = async () => {
    try {
      setLoading(true);
      if (!scope) {
        setPlans([]);
        return;
      }
      const [planRows, members] = await Promise.all([
        planService.list(scope),
        memberService.list(scope).catch(() => [])
      ]);
      setPlans(planRows.map((row) => ({
        ...row,
        benefits: parseList(row.benefits).length ? row.benefits : row.features
      })));
      const byId = {};
      const byName = {};
      members.forEach((m) => {
        if (m.plan_id) byId[m.plan_id] = (byId[m.plan_id] || 0) + 1;
        if (m.membership_type) byName[m.membership_type] = (byName[m.membership_type] || 0) + 1;
      });
      setRefById(byId);
      setRefByName(byName);
    } catch (err) {
      console.error("Error fetching plans:", err);
      notify("Could not load membership plans", "error");
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    fetchPlans();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [scope?.orgId]);

  const referenceCount = (plan) => (refById[plan.id] || 0) + (refByName[plan.name] || 0);
  const importedTemplateIds = useMemo(
    () => new Set(plans.map((p) => p.source_template_id).filter(Boolean)),
    [plans]
  );

  const handleDeletePlan = async (plan) => {
    if (!confirm(`Delete "${plan.name}"? This cannot be undone.`)) return;
    try {
      await planService.remove(scope, plan.id);
      await logAudit("warning", `Plan deleted: ${plan.name}`, user?.username || "staff", "plan_delete");
      fetchPlans();
      notify("Plan deleted", "success");
    } catch (error) {
      notify(error?.message || "Failed to delete plan", "error");
    }
  };

  const handleToggleStatus = async (plan) => {
    const next = plan.status === "active" ? "inactive" : "active";
    try {
      await planService.update(scope, plan.id, { status: next });
      await logAudit("info", `Plan ${next}: ${plan.name}`, user?.username || "staff", `plan_lifecycle_${next}`);
      fetchPlans();
      notify(next === "inactive" ? "Plan deactivated" : next === "active" ? "Plan published" : "Plan saved as draft", "success");
    } catch (error) {
      notify(`Failed to update status: ${error.message}`, "error");
    }
  };

  const filteredPlans = plans.filter((p) => statusFilter === "all" || p.status === statusFilter || (!p.status && statusFilter === "active"));

  if (loading) {
    return <div className="h-[60vh] flex items-center justify-center">
      <ShieldCheck className="h-10 w-10 text-slate-900 animate-pulse" />
    </div>;
  }

  return (
    <div className="space-y-10 pb-20 animate-in fade-in duration-500">
      <div className="flex flex-col md:flex-row md:items-center justify-between gap-6">
        <div>
          <h1 className="text-3xl font-black text-slate-900 tracking-tight">Membership Plans</h1>
          <p className="text-slate-500 font-medium mt-1">Manage gym membership tiers, pricing and offers.</p>
        </div>
        <div className="flex flex-wrap gap-3">
          <Button variant="outline" className="rounded-xl px-6 h-12" icon={Download} onClick={() => setShowTemplates(true)}>Template Library</Button>
          <Button variant="primary" className="rounded-xl px-6 h-12" icon={Plus} onClick={() => setEditorPlan(null)}>New Plan</Button>
        </div>
      </div>

      {plans.length === 0 ? (
        <Card className="rounded-3xl border-4 border-dashed border-slate-100 p-16 text-center bg-white">
          <div className="h-16 w-16 bg-slate-50 rounded-2xl flex items-center justify-center mx-auto mb-6">
            <Crown className="h-8 w-8 text-slate-300" />
          </div>
          <h3 className="text-2xl font-black text-slate-900">No plans yet</h3>
          <p className="text-slate-500 mt-2 text-sm max-w-md mx-auto font-medium">
            Import standard membership templates to get started, or create a fully custom plan.
          </p>
          <div className="flex flex-wrap gap-3 justify-center mt-8">
            <Button variant="primary" className="rounded-xl px-6 h-12" icon={Plus} onClick={() => setEditorPlan(null)}>New Plan</Button>
            <Button variant="outline" className="rounded-xl px-6 h-12" icon={Download} onClick={() => setShowTemplates(true)}>Browse Templates</Button>
          </div>
        </Card>
      ) : (
        <>
          <div className="flex bg-slate-100 p-1 rounded-2xl shadow-inner border border-slate-200 w-fit">
            {FILTERS.map((f) => (
              <button
                key={f}
                onClick={() => setStatusFilter(f)}
                className={`h-10 px-5 rounded-xl text-[10px] font-black uppercase tracking-widest transition-all ${statusFilter === f ? "bg-white text-indigo-600 shadow-md" : "text-slate-400 hover:text-slate-900"}`}
              >
                {f}
              </button>
            ))}
          </div>

          {filteredPlans.length === 0 ? (
            <Card className="rounded-3xl border-slate-100 p-16 text-center bg-white">
              <h3 className="text-xl font-black text-slate-900">No {statusFilter} plans</h3>
              <p className="text-slate-400 mt-2 text-sm font-medium">Try a different status filter.</p>
            </Card>
          ) : (
            <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-8">
              {filteredPlans.map((plan) => {
                const benefits = parseList(plan.benefits).length ? parseList(plan.benefits) : parseList(plan.features);
                const refs = referenceCount(plan);
                const inUse = refs > 0;
                const status = plan.status || "active";
                return (
                  <Card key={plan.id} className={`rounded-3xl border-0 shadow-xl shadow-slate-200/40 bg-white overflow-hidden flex flex-col group hover:-translate-y-1 transition-all ${status === "active" ? "" : "opacity-80"}`}>
                    <div className="p-8 pb-0">
                      <div className="flex justify-between items-start mb-6">
                        <div className="h-12 w-12 rounded-xl flex items-center justify-center shadow-lg bg-slate-900 text-white">
                          {plan.is_featured ? <Star className="h-6 w-6 fill-amber-400 text-amber-400" /> : <Crown className="h-6 w-6" />}
                        </div>
                        <div className="flex gap-2">
                          <button onClick={() => setEditorPlan(plan)} title="Edit" className="p-2 text-slate-400 hover:text-indigo-600 transition-colors"><Edit className="h-4 w-4" /></button>
                          <button
                            onClick={() => handleToggleStatus(plan)}
                            title={status === "active" ? "Deactivate plan" : "Publish plan"}
                            className={`p-2 transition-colors ${status === "active" ? "text-slate-400 hover:text-amber-600" : "text-slate-400 hover:text-emerald-600"}`}
                          >
                            <Power className="h-4 w-4" />
                          </button>
                          {!inUse && <button onClick={() => handleDeletePlan(plan)} title="Delete" className="p-2 text-slate-400 hover:text-rose-600 transition-colors"><Trash2 className="h-4 w-4" /></button>}
                        </div>
                      </div>
                      <div className="flex items-center gap-2 mb-1 flex-wrap">
                        <h3 className="text-xl font-black text-slate-900">{plan.name}</h3>
                        {plan.is_featured && <Star className="h-4 w-4 fill-amber-400 text-amber-400" />}
                        <span className={`px-2 py-0.5 rounded-full border text-[8px] font-black uppercase tracking-widest ${STATUS_BADGES[status] || STATUS_BADGES.active}`}>
                          {status}
                        </span>
                        {plan.source_template_id && <span className="px-2 py-0.5 rounded-full bg-indigo-50 text-indigo-500 border border-indigo-100 text-[8px] font-black uppercase tracking-widest">Template</span>}
                      </div>
                      {plan.short_description && <p className="text-xs text-slate-500 font-medium mb-2 line-clamp-2">{plan.short_description}</p>}
                      <PlanPrice plan={plan} />
                      <p className="mt-1 text-[11px] font-bold uppercase tracking-widest text-slate-400">/ {durationLabel(plan)}</p>
                    </div>

                    <div className="p-8 flex-1">
                      {benefits.length > 0 ? (
                        <ul className="space-y-3">
                          {benefits.slice(0, 5).map((b, i) => (
                            <li key={i} className="flex items-center gap-3 text-sm font-bold text-slate-600">
                              <div className="h-5 w-5 bg-emerald-50 text-emerald-600 rounded-full flex items-center justify-center shrink-0">
                                <Check className="h-3 w-3" />
                              </div>
                              {b}
                            </li>
                          ))}
                          {benefits.length > 5 && <li className="text-xs font-bold text-slate-400 pl-8">+{benefits.length - 5} more benefits</li>}
                        </ul>
                      ) : (
                        <p className="text-sm font-medium text-slate-400 italic">No benefits listed</p>
                      )}
                      <div className="mt-4 flex flex-wrap gap-2">
                        {Number(plan.member_capacity) > 1 && (
                          <span className="inline-flex items-center gap-1 rounded-full bg-indigo-50 px-2.5 py-1 text-[10px] font-black uppercase tracking-widest text-indigo-600">
                            <Users className="h-3 w-3" /> {plan.member_capacity} members
                          </span>
                        )}
                        {plan.access_type && plan.access_type !== "full" && (
                          <span className="inline-flex items-center gap-1 rounded-full bg-slate-100 px-2.5 py-1 text-[10px] font-black uppercase tracking-widest text-slate-500">
                            {plan.access_type === "off_peak" ? "Off-peak" : "Restricted"}
                            {plan.visit_limit ? ` · ${plan.visit_limit} visits` : ""}
                          </span>
                        )}
                      </div>
                    </div>

                    <div className="p-8 pt-0 mt-auto">
                      {inUse && <p className="flex items-center gap-1.5 text-[10px] font-bold text-slate-400 mb-3">
                        <Users className="h-3 w-3" /> In use by {refs} member{refs > 1 ? "s" : ""} — delete disabled, deactivate instead.
                      </p>}
                      <Button variant="outline" className="w-full rounded-xl group-hover:bg-slate-900 group-hover:text-white transition-all" icon={ArrowRight} onClick={() => setEditorPlan(plan)}>Edit Plan</Button>
                    </div>
                  </Card>
                );
              })}
            </div>
          )}
        </>
      )}

      {editorPlan !== undefined && scope && (
        <PlanEditorModal
          plan={editorPlan}
          scope={scope}
          onClose={() => setEditorPlan(undefined)}
          onSaved={() => { setEditorPlan(undefined); fetchPlans(); notify(editorPlan ? "Plan updated" : "Plan created", "success"); }}
        />
      )}

      {showTemplates && scope && (
        <TemplateLibraryModal
          scope={scope}
          importedIds={importedTemplateIds}
          onClose={() => setShowTemplates(false)}
          onImported={(t) => { setShowTemplates(false); fetchPlans(); notify(`"${t.name}" imported as a draft — customize and publish when ready.`, "success"); }}
        />
      )}
    </div>
  );
};

export default MembershipPlans;
