import { useCallback, useEffect, useState } from "react";
import { platformService } from "../../lib/services";
import { buildActivationMailto, buildKeyDeliveryMailto } from "../../lib/enquiryMailto";

const STATUSES = ["NEW", "CONTACTED", "UNDER_REVIEW", "APPROVED", "ACTIVATION_KEY_ISSUED", "REJECTED", "COMPLETED"];
const STATUS_LABEL = {
  UNDER_REVIEW: "Under review",
  ACTIVATION_KEY_ISSUED: "Key issued",
  REJECTED: "Rejected",
};
const label = (s) => STATUS_LABEL[s] ?? s.charAt(0) + s.slice(1).toLowerCase();

// Mirrors backend ACTIVATION_TRANSITIONS minus ACTIVATION_KEY_ISSUED and
// COMPLETED, which are unreachable via PATCH by design: issuance goes through
// the dedicated issue-key endpoint and completion only via redemption.
const TRANSITIONS = {
  NEW: ["CONTACTED", "UNDER_REVIEW", "REJECTED"],
  CONTACTED: ["UNDER_REVIEW", "APPROVED", "REJECTED"],
  UNDER_REVIEW: ["APPROVED", "REJECTED"],
  APPROVED: ["REJECTED"],
};
const TERMINAL = new Set(["REJECTED", "COMPLETED"]);

const badge = (s) => {
  const cls =
    s === "NEW" ? "bg-blue-100 text-blue-700"
    : s === "APPROVED" ? "bg-emerald-100 text-emerald-700"
    : s === "ACTIVATION_KEY_ISSUED" ? "bg-violet-100 text-violet-700"
    : s === "COMPLETED" ? "bg-emerald-100 text-emerald-700"
    : TERMINAL.has(s) ? "bg-slate-200 text-slate-500"
    : "bg-slate-100 text-slate-600";
  return <span className={`rounded-full px-2 py-0.5 text-xs font-bold ${cls}`}>{label(s)}</span>;
};

const fmtDate = (iso) => (iso ? new Date(iso).toLocaleString() : "—");

export default function ActivationRequests() {
  const [stats, setStats] = useState(null);
  const [data, setData] = useState(null);
  const [status, setStatus] = useState("");
  const [q, setQ] = useState("");
  const [qInput, setQInput] = useState("");
  const [page, setPage] = useState(0);
  const [size, setSize] = useState(20);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState(null);
  const [detail, setDetail] = useState(null);
  const [detailLoading, setDetailLoading] = useState(false);
  const [busy, setBusy] = useState(false);
  const [actionErr, setActionErr] = useState(null);
  const [note, setNote] = useState("");
  const [confirmContact, setConfirmContact] = useState(false);
  const [confirmIssue, setConfirmIssue] = useState(false);
  const [confirmKeySent, setConfirmKeySent] = useState(false);
  const [issuedKey, setIssuedKey] = useState(null); // one-time raw key — memory only
  const [copied, setCopied] = useState(false);

  const loadStats = useCallback(() => {
    platformService.activationRequestStats().then(setStats).catch(() => setStats(null));
  }, []);

  const load = useCallback(() => {
    setLoading(true);
    setError(null);
    platformService
      .activationRequests({ status: status || undefined, q: q || undefined, page, size })
      .then(setData)
      .catch((e) => setError(e.message))
      .finally(() => setLoading(false));
  }, [status, q, page, size]);

  useEffect(() => { loadStats(); }, [loadStats]);
  useEffect(() => { load(); }, [load]);

  const refreshDetail = async (id) => {
    try {
      setDetail(await platformService.activationRequest(id));
    } catch { /* list refresh below still applies */ }
  };

  const openDetail = async (id) => {
    setDetailLoading(true);
    setActionErr(null);
    setNote("");
    setConfirmContact(false);
    setConfirmIssue(false);
    setConfirmKeySent(false);
    setIssuedKey(null);
    setCopied(false);
    try {
      setDetail(await platformService.activationRequest(id));
    } catch (e) {
      setActionErr(e.message);
    } finally {
      setDetailLoading(false);
    }
  };

  const doUpdate = async (payload) => {
    if (busy || !detail) return;
    setBusy(true);
    setActionErr(null);
    try {
      await platformService.updateActivationRequest(detail.id, payload);
      await refreshDetail(detail.id);
      load();
      loadStats();
    } catch (e) {
      setActionErr(e.message);
    } finally {
      setBusy(false);
    }
  };

  const doMarkContacted = async () => {
    if (busy || !detail) return;
    setBusy(true);
    setActionErr(null);
    try {
      setDetail(await platformService.markActivationRequestContacted(detail.id));
      setConfirmContact(false);
      load();
      loadStats();
    } catch (e) {
      setActionErr(e.message);
    } finally {
      setBusy(false);
    }
  };

  const doIssueKey = async () => {
    if (busy || !detail) return;
    setBusy(true);
    setActionErr(null);
    try {
      const res = await platformService.issueActivationKey(detail.id);
      // Raw key lives only in component state for this response — never
      // persisted, logged, or recoverable later.
      setIssuedKey(res);
      setConfirmIssue(false);
      setCopied(false);
      await refreshDetail(detail.id);
      load();
      loadStats();
    } catch (e) {
      // Ambiguous failure (e.g. timeout): the key may already be issued.
      // Refresh the detail instead of retrying — never auto-retry issuance.
      setActionErr(`${e.message} — refreshing request state; check whether a key was already issued before retrying.`);
      await refreshDetail(detail.id);
      load();
      loadStats();
    } finally {
      setBusy(false);
    }
  };

  const doMarkKeySent = async () => {
    if (busy || !detail) return;
    setBusy(true);
    setActionErr(null);
    try {
      setDetail(await platformService.markActivationKeySent(detail.id));
      setConfirmKeySent(false);
      load();
      loadStats();
    } catch (e) {
      setActionErr(e.message);
    } finally {
      setBusy(false);
    }
  };

  const copyKey = async () => {
    if (!issuedKey?.key) return;
    try {
      await navigator.clipboard.writeText(issuedKey.key);
      setCopied(true);
      setTimeout(() => setCopied(false), 2000);
    } catch {
      setActionErr("Could not copy automatically — select and copy the key manually.");
    }
  };

  const clearFilters = () => {
    setStatus("");
    setQ("");
    setQInput("");
    setPage(0);
  };

  const currentStatus = detail?.status;
  const actions = currentStatus ? TRANSITIONS[currentStatus] ?? [] : [];
  const canMarkContacted = currentStatus && ["NEW", "CONTACTED"].includes(currentStatus);
  const canIssueKey = currentStatus === "APPROVED" && !detail?.activation_key_id;
  const showContactSection = currentStatus && !TERMINAL.has(currentStatus);
  const keyIssued = currentStatus === "ACTIVATION_KEY_ISSUED" && !!detail?.activation_key_id;

  return (
    <div>
      <div className="flex items-center justify-between">
        <div>
          <h1 className="text-2xl font-extrabold">Activation Requests</h1>
          <p className="mt-1 text-sm text-slate-500">Gym activation applications — review, approve and issue keys.</p>
        </div>
        <button onClick={() => { load(); loadStats(); }} className="rounded-lg border border-slate-300 px-4 py-2 text-sm font-bold hover:bg-slate-50">
          Refresh
        </button>
      </div>

      {stats && (
        <div className="mt-5 grid grid-cols-2 gap-3 sm:grid-cols-4 lg:grid-cols-8">
          {[
            ["total", "Total"], ["new", "New"], ["contacted", "Contacted"], ["under_review", "Under review"],
            ["approved", "Approved"], ["rejected", "Rejected"], ["activation_key_issued", "Key issued"], ["completed", "Completed"],
          ].map(([key, l]) => (
            <div key={key} className="rounded-xl border border-slate-200 bg-white p-3 text-center">
              <p className="text-xl font-extrabold">{stats[key] ?? 0}</p>
              <p className="text-[11px] font-semibold uppercase tracking-wide text-slate-400">{l}</p>
            </div>
          ))}
        </div>
      )}

      <div className="mt-5 flex flex-wrap items-center gap-3">
        <form
          className="flex gap-2"
          onSubmit={(e) => { e.preventDefault(); setQ(qInput); setPage(0); }}
        >
          <input
            value={qInput}
            onChange={(e) => setQInput(e.target.value)}
            placeholder="Search name, gym or email…"
            className="w-64 rounded-lg border border-slate-300 px-3 py-2 text-sm"
            aria-label="Search activation requests"
          />
          <button type="submit" className="rounded-lg bg-slate-900 px-3 py-2 text-sm font-bold text-white">Search</button>
        </form>
        <select
          value={status}
          onChange={(e) => { setStatus(e.target.value); setPage(0); }}
          className="rounded-lg border border-slate-300 px-3 py-2 text-sm"
          aria-label="Filter by status"
        >
          <option value="">All statuses</option>
          {STATUSES.map((s) => <option key={s} value={s}>{label(s)}</option>)}
        </select>
        <select
          value={size}
          onChange={(e) => { setSize(Number(e.target.value)); setPage(0); }}
          className="rounded-lg border border-slate-300 px-3 py-2 text-sm"
          aria-label="Page size"
        >
          {[10, 20, 50].map((n) => <option key={n} value={n}>{n} / page</option>)}
        </select>
        {(status || q) && (
          <button onClick={clearFilters} className="text-sm font-semibold text-brand-700 underline">Clear filters</button>
        )}
      </div>

      <div className="mt-4 overflow-x-auto rounded-xl border border-slate-200 bg-white">
        {loading ? (
          <p className="p-6 text-sm text-slate-500">Loading activation requests…</p>
        ) : error ? (
          <div className="p-6">
            <p className="text-sm font-semibold text-red-700">{error}</p>
            <button onClick={load} className="mt-2 rounded-lg border border-slate-300 px-3 py-1.5 text-sm font-bold">Retry</button>
          </div>
        ) : !data || data.items.length === 0 ? (
          <p className="p-6 text-sm text-slate-500">
            {status || q ? "No activation requests match the current filters." : "No activation requests yet — public submissions and converted enquiries will appear here."}
          </p>
        ) : (
          <table className="w-full min-w-[720px] text-sm">
            <thead>
              <tr className="border-b border-slate-200 text-left text-xs font-semibold uppercase tracking-wide text-slate-400">
                <th className="px-4 py-3">Applicant</th>
                <th className="px-4 py-3">Organization</th>
                <th className="px-4 py-3">Contact</th>
                <th className="px-4 py-3">City</th>
                <th className="px-4 py-3">Branches</th>
                <th className="px-4 py-3">Status</th>
                <th className="px-4 py-3">Submitted</th>
              </tr>
            </thead>
            <tbody>
              {data.items.map((r) => (
                <tr
                  key={r.id}
                  onClick={() => openDetail(r.id)}
                  className="cursor-pointer border-b border-slate-100 hover:bg-slate-50"
                >
                  <td className="px-4 py-3 font-semibold">{r.full_name}</td>
                  <td className="px-4 py-3">{r.organization_name}</td>
                  <td className="px-4 py-3 text-slate-500">
                    <div>{r.email}</div>
                    <div className="text-xs">{r.phone}</div>
                  </td>
                  <td className="px-4 py-3">{r.city}</td>
                  <td className="px-4 py-3">{r.branch_count}</td>
                  <td className="px-4 py-3">{badge(r.status)}</td>
                  <td className="px-4 py-3 text-slate-500">{fmtDate(r.created_at)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </div>

      {data && data.total_pages > 1 && (
        <div className="mt-4 flex items-center justify-between text-sm">
          <p className="text-slate-500">{data.total} activation requests — page {data.page + 1} of {data.total_pages}</p>
          <div className="flex gap-2">
            <button disabled={page === 0} onClick={() => setPage(page - 1)} className="rounded-lg border border-slate-300 px-3 py-1.5 font-bold disabled:opacity-40">Prev</button>
            <button disabled={page + 1 >= data.total_pages} onClick={() => setPage(page + 1)} className="rounded-lg border border-slate-300 px-3 py-1.5 font-bold disabled:opacity-40">Next</button>
          </div>
        </div>
      )}

      {(detail || detailLoading) && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/40 p-4" onClick={() => setDetail(null)}>
          <div className="max-h-[90vh] w-full max-w-2xl overflow-y-auto rounded-2xl bg-white p-6" onClick={(e) => e.stopPropagation()}>
            {detailLoading || !detail ? (
              <p className="text-sm text-slate-500">Loading…</p>
            ) : (
              <>
                <div className="flex items-start justify-between">
                  <div>
                    <h2 className="text-lg font-extrabold">{detail.full_name}</h2>
                    <p className="text-sm text-slate-500">{detail.organization_name} · {detail.city} · {detail.branch_count} branch(es)</p>
                  </div>
                  {badge(detail.status)}
                </div>
                <dl className="mt-4 grid grid-cols-2 gap-3 text-sm">
                  <div><dt className="text-xs font-semibold uppercase text-slate-400">Email</dt><dd>{detail.email}</dd></div>
                  <div><dt className="text-xs font-semibold uppercase text-slate-400">Phone</dt><dd>{detail.phone}</dd></div>
                  <div><dt className="text-xs font-semibold uppercase text-slate-400">Submitted</dt><dd>{fmtDate(detail.created_at)}</dd></div>
                  <div><dt className="text-xs font-semibold uppercase text-slate-400">Contacted</dt><dd>{fmtDate(detail.contacted_at)}</dd></div>
                </dl>
                {detail.message && (
                  <div className="mt-4 rounded-xl bg-slate-50 p-4 text-sm">
                    <p className="text-xs font-semibold uppercase text-slate-400">Message</p>
                    <p className="mt-1 whitespace-pre-wrap">{detail.message}</p>
                  </div>
                )}

                {(detail.activation_key_id || detail.key) && (
                  <div className="mt-4 rounded-xl border border-violet-200 bg-violet-50 p-4 text-sm">
                    <p className="text-xs font-semibold uppercase text-violet-500">Activation key</p>
                    {detail.key ? (
                      <dl className="mt-2 grid grid-cols-2 gap-2">
                        <div><dt className="text-xs text-slate-400">Key ID</dt><dd className="font-mono text-xs">{detail.key.id}</dd></div>
                        <div><dt className="text-xs text-slate-400">Label</dt><dd>{detail.key.label || "—"}</dd></div>
                        <div><dt className="text-xs text-slate-400">Expires</dt><dd>{fmtDate(detail.key.expires_at)}</dd></div>
                        <div><dt className="text-xs text-slate-400">Created by</dt><dd className="font-mono text-xs">{detail.key.created_by}</dd></div>
                        {detail.key.redeemed_at && (
                          <div className="col-span-2"><dt className="text-xs text-slate-400">Redeemed</dt><dd>{fmtDate(detail.key.redeemed_at)} by {detail.key.redeemed_by}</dd></div>
                        )}
                        {detail.key.revoked_at && (
                          <div className="col-span-2"><dt className="text-xs text-slate-400">Revoked</dt><dd>{fmtDate(detail.key.revoked_at)}</dd></div>
                        )}
                      </dl>
                    ) : (
                      <p className="mt-1 font-mono text-xs">{detail.activation_key_id}</p>
                    )}
                  </div>
                )}

                {actionErr && <p className="mt-3 rounded-lg bg-red-50 p-3 text-sm font-semibold text-red-700">{actionErr}</p>}

                {issuedKey && (
                  <div className="mt-4 rounded-xl border-2 border-amber-300 bg-amber-50 p-4">
                    <p className="text-sm font-extrabold text-amber-900">Activation key issued — shown only once</p>
                    <p className="mt-1 text-xs text-amber-800">
                      Bound to {issuedKey.intended_email}. Expires {fmtDate(issuedKey.expires_at)}.
                      Copy it now and send it to the applicant yourself — it cannot be retrieved again.
                    </p>
                    <div className="mt-3 flex items-center gap-2">
                      <code className="flex-1 break-all rounded-lg bg-white p-2 font-mono text-xs ring-1 ring-amber-200">{issuedKey.key}</code>
                      <button onClick={copyKey} className="shrink-0 rounded-lg bg-slate-900 px-3 py-2 text-xs font-bold text-white">
                        {copied ? "Copied!" : "Copy"}
                      </button>
                    </div>
                  </div>
                )}

                {keyIssued && (
                  <div className="mt-4 rounded-xl border border-sky-200 bg-sky-50 p-4 text-sm">
                    <p className="text-xs font-semibold uppercase text-sky-600">Key delivery</p>
                    {issuedKey && (
                      <div className="mt-2">
                        <a
                          href={buildKeyDeliveryMailto(detail, issuedKey)}
                          className="inline-flex items-center rounded-lg bg-slate-900 px-3 py-2 text-xs font-bold text-white hover:bg-slate-700"
                        >
                          Prepare Activation Email
                        </a>
                        <p className="mt-1 text-xs text-slate-500">
                          Opens a draft containing the key in your email app — nothing is sent or recorded
                          until you explicitly confirm delivery below.
                        </p>
                      </div>
                    )}
                    {!issuedKey && !detail.key_sent_at && (
                      <p className="mt-1 text-xs text-slate-500">
                        The raw key was shown only once at issuance and cannot be retrieved. If you no
                        longer have it, contact the applicant through another channel.
                      </p>
                    )}
                    {detail.key_sent_at ? (
                      <p className="mt-2 text-xs font-semibold text-emerald-700">
                        Marked sent {fmtDate(detail.key_sent_at)}{detail.key_sent_by ? ` by ${detail.key_sent_by}` : ""}
                      </p>
                    ) : !confirmKeySent ? (
                      <button
                        disabled={busy}
                        onClick={() => setConfirmKeySent(true)}
                        className="mt-3 rounded-lg border border-slate-300 bg-white px-3 py-1.5 text-xs font-bold hover:bg-slate-50 disabled:opacity-40"
                      >
                        Mark key as sent
                      </button>
                    ) : (
                      <div className="mt-3 rounded-lg border border-sky-300 bg-white p-3">
                        <p className="font-semibold text-sky-900">
                          I confirm that I have personally sent the activation key to the applicant.
                        </p>
                        <p className="mt-1 text-xs text-slate-500">
                          This only records the delivery in GymPro — it does not send any email.
                        </p>
                        <div className="mt-3 flex gap-2">
                          <button disabled={busy} onClick={doMarkKeySent} className="rounded-lg bg-sky-600 px-3 py-1.5 text-xs font-bold text-white disabled:opacity-40">
                            {busy ? "Recording…" : "Confirm key sent"}
                          </button>
                          <button disabled={busy} onClick={() => setConfirmKeySent(false)} className="rounded-lg border border-slate-300 px-3 py-1.5 text-xs font-bold">
                            Cancel
                          </button>
                        </div>
                      </div>
                    )}
                  </div>
                )}

                {showContactSection && (
                  <div className="mt-5 space-y-3 border-t border-slate-200 pt-4">
                    {detail.email && (
                      <div>
                        <a
                          href={buildActivationMailto(detail)}
                          className="inline-flex items-center rounded-lg bg-slate-900 px-3 py-2 text-xs font-bold text-white hover:bg-slate-700"
                        >
                          Contact via Email
                        </a>
                        <p className="mt-1 text-xs text-slate-400">
                          Opens a draft in your email app — nothing is sent or recorded until you click
                          &quot;Mark as contacted&quot; after sending.
                        </p>
                      </div>
                    )}
                    <div className="flex flex-wrap gap-2">
                      {actions.map((s) => (
                        <button
                          key={s}
                          disabled={busy}
                          onClick={() => doUpdate({ status: s })}
                          className="rounded-lg border border-slate-300 px-3 py-1.5 text-xs font-bold hover:bg-slate-50 disabled:opacity-40"
                        >
                          Mark {label(s)}
                        </button>
                      ))}
                      {canMarkContacted && !confirmContact && (
                        <button
                          disabled={busy}
                          onClick={() => setConfirmContact(true)}
                          className="rounded-lg bg-brand-700 px-3 py-1.5 text-xs font-bold text-white hover:bg-brand-600 disabled:opacity-40"
                        >
                          Mark as contacted
                        </button>
                      )}
                      {canIssueKey && !confirmIssue && !issuedKey && (
                        <button
                          disabled={busy}
                          onClick={() => setConfirmIssue(true)}
                          className="rounded-lg bg-violet-600 px-3 py-1.5 text-xs font-bold text-white hover:bg-violet-500 disabled:opacity-40"
                        >
                          Issue activation key
                        </button>
                      )}
                    </div>
                    {canMarkContacted && confirmContact && (
                      <div className="rounded-xl border border-brand-200 bg-brand-50 p-4 text-sm">
                        <p className="font-semibold text-brand-800">
                          Record that you have personally contacted {detail.full_name}?
                          This only logs the contact in GymPro — it does not send any email.
                        </p>
                        <div className="mt-3 flex gap-2">
                          <button disabled={busy} onClick={doMarkContacted} className="rounded-lg bg-brand-700 px-3 py-1.5 text-xs font-bold text-white disabled:opacity-40">
                            {busy ? "Recording…" : "Yes, mark as contacted"}
                          </button>
                          <button disabled={busy} onClick={() => setConfirmContact(false)} className="rounded-lg border border-slate-300 px-3 py-1.5 text-xs font-bold">
                            Cancel
                          </button>
                        </div>
                      </div>
                    )}
                    {canIssueKey && confirmIssue && !issuedKey && (
                      <div className="rounded-xl border border-violet-200 bg-violet-50 p-4 text-sm">
                        <p className="font-semibold text-violet-900">
                          Issue an activation key for {detail.full_name} ({detail.organization_name})?
                        </p>
                        <ul className="mt-2 list-disc pl-5 text-violet-800">
                          <li>The key is bound to {detail.email} — only that account can redeem it.</li>
                          <li>It expires 14 days after issuance.</li>
                          <li>The raw key is shown <strong>once</strong> — copy it and deliver it manually.</li>
                        </ul>
                        <div className="mt-3 flex gap-2">
                          <button disabled={busy} onClick={doIssueKey} className="rounded-lg bg-violet-600 px-3 py-1.5 text-xs font-bold text-white disabled:opacity-40">
                            {busy ? "Issuing…" : "Confirm issuance"}
                          </button>
                          <button disabled={busy} onClick={() => setConfirmIssue(false)} className="rounded-lg border border-slate-300 px-3 py-1.5 text-xs font-bold">
                            Cancel
                          </button>
                        </div>
                      </div>
                    )}
                    <div>
                      <label className="text-xs font-semibold uppercase text-slate-400" htmlFor="activation-note">Internal note</label>
                      <div className="mt-1 flex gap-2">
                        <input
                          id="activation-note"
                          value={note}
                          onChange={(e) => setNote(e.target.value)}
                          placeholder="Private note — never shown publicly"
                          className="flex-1 rounded-lg border border-slate-300 px-3 py-2 text-sm"
                        />
                        <button
                          disabled={busy || !note.trim()}
                          onClick={() => { doUpdate({ note: note.trim() }); setNote(""); }}
                          className="rounded-lg border border-slate-300 px-3 py-2 text-sm font-bold disabled:opacity-40"
                        >
                          Add note
                        </button>
                      </div>
                    </div>
                  </div>
                )}

                {detail.internal_notes && (
                  <div className="mt-4">
                    <p className="text-xs font-semibold uppercase text-slate-400">Internal notes</p>
                    <pre className="mt-1 whitespace-pre-wrap rounded-xl bg-amber-50 p-3 text-sm text-amber-900">{detail.internal_notes}</pre>
                  </div>
                )}

                {detail.events?.length > 0 && (
                  <div className="mt-4">
                    <p className="text-xs font-semibold uppercase text-slate-400">Activity</p>
                    <ul className="mt-2 space-y-1.5">
                      {[...detail.events].reverse().map((ev) => (
                        <li key={ev.id} className="text-xs text-slate-500">
                          <span className="font-semibold text-slate-700">{ev.event_type}</span>
                          {ev.previous_status && ` ${ev.previous_status} → ${ev.new_status ?? ""}`}
                          {ev.description ? ` — ${ev.description}` : ""}
                          {" · "}{fmtDate(ev.created_at)}
                        </li>
                      ))}
                    </ul>
                  </div>
                )}

                <div className="mt-6 flex justify-end">
                  <button onClick={() => setDetail(null)} className="rounded-lg px-4 py-2 text-sm font-semibold text-slate-500">Close</button>
                </div>
              </>
            )}
          </div>
        </div>
      )}
    </div>
  );
}
