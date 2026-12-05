import { useEffect, useState } from "react";
import { X, Download, Check, Crown, Users, Clock } from "lucide-react";
import { Button, Card } from "../ui";
import { planTemplateService } from "../../lib/services";
import { parseList, formatPrice, durationLabel } from "../../lib/planPricing";

/**
 * Global template catalogue. Templates are read-only references — import
 * creates an independent draft plan in the caller's org. `importedIds` is
 * the set of source_template_id values already present so re-import is
 * visibly blocked (the backend also rejects with 409).
 */
const TemplateLibraryModal = ({ scope, importedIds = new Set(), onClose, onImported }) => {
  const [templates, setTemplates] = useState(null);
  const [error, setError] = useState(null);
  const [busyId, setBusyId] = useState(null);
  const [imported, setImported] = useState(new Set(importedIds));

  useEffect(() => {
    let cancelled = false;
    planTemplateService.list(scope)
      .then((rows) => { if (!cancelled) setTemplates(rows); })
      .catch((err) => { if (!cancelled) setError(err?.message || "Could not load templates"); });
    return () => { cancelled = true; };
  }, [scope]);

  const handleImport = async (t) => {
    setBusyId(t.id);
    setError(null);
    try {
      await planTemplateService.importTemplate(scope, t.id);
      setImported((s) => new Set(s).add(t.id));
      onImported?.(t);
    } catch (err) {
      setError(err?.message || "Import failed");
    } finally {
      setBusyId(null);
    }
  };

  return (
    <div className="fixed inset-0 z-[100] flex items-center justify-center p-4 backdrop-blur-md bg-slate-900/40 text-slate-900">
      <Card className="w-full max-w-4xl bg-white rounded-3xl border-0 shadow-3xl max-h-[90vh] flex flex-col">
        <div className="flex items-start justify-between p-8 pb-4">
          <div>
            <h3 className="text-2xl font-black text-slate-900 tracking-tight">Template Library</h3>
            <p className="text-slate-500 font-medium mt-1 text-sm">
              Standard GymPro membership templates — import a copy, then customize pricing and benefits for your gym.
            </p>
          </div>
          <button onClick={onClose} className="p-3 hover:bg-slate-100 rounded-2xl transition-colors" aria-label="Close">
            <X className="h-5 w-5 text-slate-400" />
          </button>
        </div>

        <div className="px-8 pb-8 overflow-y-auto">
          {error && (
            <div className="mb-4 rounded-xl bg-rose-50 border border-rose-100 px-4 py-3 text-sm font-semibold text-rose-700">{error}</div>
          )}
          {!templates && !error && (
            <div className="py-16 flex justify-center"><div className="h-8 w-8 animate-spin rounded-full border-4 border-slate-900 border-t-transparent" /></div>
          )}
          {templates && (
            <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
              {templates.map((t) => {
                const benefits = parseList(t.benefits);
                const isImported = imported.has(t.id);
                return (
                  <div key={t.id} className="rounded-2xl border border-slate-200 p-5 flex flex-col">
                    <div className="flex items-start justify-between gap-3">
                      <div className="min-w-0">
                        <div className="flex items-center gap-2">
                          <h4 className="font-black text-slate-900 truncate">{t.name}</h4>
                          {Number(t.member_capacity) > 1 && <Users className="h-3.5 w-3.5 text-indigo-500 shrink-0" />}
                        </div>
                        <p className="text-xs text-slate-500 mt-0.5">{t.short_description || durationLabel(t)}</p>
                      </div>
                      <div className="text-right shrink-0">
                        <p className="text-lg font-black text-slate-900">{formatPrice(t.reference_price, t.currency)}</p>
                        <p className="text-[10px] font-bold uppercase tracking-widest text-slate-400">{durationLabel(t)}</p>
                      </div>
                    </div>
                    {benefits.length > 0 && (
                      <ul className="mt-3 space-y-1 flex-1">
                        {benefits.slice(0, 3).map((b, i) => (
                          <li key={i} className="flex items-center gap-2 text-xs font-semibold text-slate-600">
                            <span className="h-1.5 w-1.5 rounded-full bg-slate-300" />{b}
                          </li>
                        ))}
                        {benefits.length > 3 && <li className="text-[11px] font-bold text-slate-400">+{benefits.length - 3} more</li>}
                      </ul>
                    )}
                    <div className="mt-4 flex items-center justify-between gap-2">
                      <span className="text-[10px] font-bold text-slate-400 flex items-center gap-1">
                        <Clock className="h-3 w-3" /> v{t.version}
                        {Number(t.member_capacity) > 1 && ` · up to ${t.member_capacity} members`}
                      </span>
                      <Button
                        variant={isImported ? "outline" : "primary"}
                        className="rounded-xl h-9 px-4 text-[10px] font-black uppercase tracking-widest"
                        icon={isImported ? Check : Download}
                        loading={busyId === t.id}
                        disabled={isImported}
                        onClick={() => handleImport(t)}
                      >
                        {isImported ? "Imported" : "Import"}
                      </Button>
                    </div>
                  </div>
                );
              })}
            </div>
          )}
          {templates && templates.length === 0 && (
            <div className="py-16 text-center">
              <Crown className="h-10 w-10 text-slate-300 mx-auto mb-4" />
              <p className="text-sm font-semibold text-slate-500">No templates available right now.</p>
            </div>
          )}
        </div>
      </Card>
    </div>
  );
};

export default TemplateLibraryModal;
