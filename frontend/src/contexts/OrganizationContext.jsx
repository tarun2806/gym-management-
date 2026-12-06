import { createContext, useContext, useState, useEffect, useCallback, useRef } from "react";
import { api, ApiError } from "../lib/api";
import { roleHas, resolveOrgRole } from "../lib/permissions";
import { clearCache } from "../lib/cache";
import { useAuth } from "./AuthContext";
const OrganizationContext = createContext(void 0);
const orgStorageKey = (uid) => `gympro:org:${uid}`;
const branchStorageKey = (uid, orgId) => `gympro:branch:${uid}:${orgId}`;
const readStored = (key) => {
  try {
    return window.localStorage.getItem(key);
  } catch {
    return null;
  }
};
const writeStored = (key, value) => {
  try {
    if (value === null) window.localStorage.removeItem(key);
    else window.localStorage.setItem(key, value);
  } catch {
  }
};
const mapOrg = (row) => {
  const { settings, ...rest } = row;
  let parsed;
  if (typeof settings === "string") {
    try {
      parsed = JSON.parse(settings);
    } catch {
      parsed = void 0;
    }
  } else {
    parsed = settings;
  }
  return { ...rest, settings: parsed };
};
const mapBranch = (row) => {
  const { organization_id, ...rest } = row;
  return { ...rest, org_id: String(organization_id ?? "") };
};
const mapMembership = (row) => {
  const { organization_id, ...rest } = row;
  return { ...rest, org_id: String(organization_id ?? "") };
};
const OrganizationProvider = ({ children }) => {
  const { user, isAuthenticated, isLoading: authLoading } = useAuth();
  const [currentOrganization, setCurrentOrganizationState] = useState(null);
  const [currentBranch, setCurrentBranchState] = useState(null);
  const [organizations, setOrganizations] = useState([]);
  const [branches, setBranches] = useState([]);
  const [memberships, setMemberships] = useState([]);
  const [isLoading, setIsLoading] = useState(true);
  const [loadError, setLoadError] = useState(false);
  const [reloadNonce, setReloadNonce] = useState(0);
  const loadSeq = useRef(0);
  const lastUid = useRef(null);
  const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
  const resetTenantState = useCallback(() => {
    setCurrentOrganizationState(null);
    setCurrentBranchState(null);
    setOrganizations([]);
    setBranches([]);
    setMemberships([]);
    clearCache();
  }, []);
  const loadBranchesForOrg = useCallback(async (orgId) => {
    try {
      const rows = await api(`/api/organizations/${orgId}/branches`, {
        scope: { orgId }
      });
      const mapped = rows.map(mapBranch);
      mapped.sort((a, b) => (a.name || "").localeCompare(b.name || ""));
      setBranches(mapped);
    } catch (err) {
      console.error("Error fetching branches:", err);
      setBranches([]);
    }
  }, []);
  const loadMemberships = useCallback(async () => {
    const rows = await api("/api/me/memberships");
    return rows.map(mapMembership);
  }, []);
  const selectOrganization = useCallback((org, opts) => {
    if (!user) return;
    setCurrentOrganizationState(org);
    setCurrentBranchState(null);
    setBranches([]);
    clearCache();
    if (opts?.persist !== false) {
      writeStored(orgStorageKey(user.id), org?.id ?? null);
      writeStored(branchStorageKey(user.id, org?.id ?? ""), null);
    }
    if (org) {
      void loadBranchesForOrg(org.id);
    }
  }, [user, loadBranchesForOrg]);
  useEffect(() => {
    const seq = ++loadSeq.current;
    if (!isAuthenticated || !user) {
      lastUid.current = null;
      resetTenantState();
      setIsLoading(false);
      return;
    }
    let cancelled = false;
    const load = async () => {
      setIsLoading(true);
      setLoadError(false);
      const uid = user.id;
      // Account switch (A -> B without an intervening signed-out render):
      // drop the previous account's org/branch before any B-scoped fetch so
      // stale tenant state can never leak across identities.
      if (lastUid.current !== uid) {
        lastUid.current = uid;
        resetTenantState();
      }
      // Bounded retry for transient failures (cold start, 502/503/504,
      // network drops, timeouts). A failed request must NEVER be treated as
      // an authoritative empty membership list — existing tenant state is
      // preserved until a real response arrives.
      const delays = [800, 1600, 3200, 6400];
      let rows;
      let orgRows;
      let failed = false;
      for (let attempt = 0; attempt <= delays.length; attempt++) {
        if (cancelled || seq !== loadSeq.current) return;
        try {
          rows = await loadMemberships();
          orgRows = await api("/api/organizations");
          failed = false;
          break;
        } catch (err) {
          const transient = !(err instanceof ApiError)
            || err.status === 0 || err.status === 429 || err.status >= 500;
          if (!transient || attempt === delays.length) {
            console.error("Error loading organization context:", err);
            failed = true;
            break;
          }
          await sleep(delays[attempt] * (0.5 + Math.random()));
        }
      }
      if (cancelled || seq !== loadSeq.current) return;
      if (failed) {
        // Keep whatever tenant state exists (possibly none on a cold load) —
        // loadError drives the reconnect UI instead of a false
        // "no membership" verdict. Nothing is cleared or guessed here.
        setLoadError(true);
        setIsLoading(false);
        return;
      }
      {
        const active = rows
            .filter((m) => m.status !== "suspended" && m.status !== "pending");
        setMemberships(active);
        const orgs = orgRows.map(mapOrg).filter((o) => o.status !== "suspended");
        if (cancelled || seq !== loadSeq.current) return;
        setOrganizations(orgs);
        const storedOrgId = readStored(orgStorageKey(uid));
        // Tenant context must come from an actual membership. Platform admins
        // legitimately see every org in the switcher but must never inherit one
        // implicitly — they land on platform scope until they explicitly pick.
        const memberOrgIds = new Set(active.map((m) => m.org_id));
        const initial = orgs.find((o) => o.id === storedOrgId && memberOrgIds.has(o.id))
          ?? (user.platformAdmin ? null : orgs.find((o) => memberOrgIds.has(o.id)) ?? orgs[0] ?? null);
        setCurrentOrganizationState(initial);
        setCurrentBranchState(null);
        setBranches([]);
        // Persist the resolved org so scope-less API calls still send
        // X-Org-Id through the localStorage fallback in api(). Clearing the
        // keys when nothing resolves keeps stale tenant ids from leaking
        // into requests for users with no org (e.g. platform admins).
        writeStored(orgStorageKey(uid), initial?.id ?? null);
        writeStored(branchStorageKey(uid, initial?.id ?? ""), null);
        if (initial) {
          void loadBranchesForOrg(initial.id);
        }
      }
      if (!cancelled) setIsLoading(false);
    };
    void load();
    return () => {
      cancelled = true;
    };
  }, [user?.id, isAuthenticated, reloadNonce]);
  useEffect(() => {
    if (!user) return;
    const onStorage = (e) => {
      if (e.key !== orgStorageKey(user.id)) return;
      const orgId = e.newValue;
      const org = organizations.find((o) => o.id === orgId) ?? null;
      if ((currentOrganization?.id ?? null) === orgId) return;
      selectOrganization(org, { persist: false });
    };
    window.addEventListener("storage", onStorage);
    return () => window.removeEventListener("storage", onStorage);
  }, [user, organizations, currentOrganization, selectOrganization]);
  const lastMembershipRefresh = useRef(0);
  useEffect(() => {
    if (!user) return;
    const onFocus = () => {
      const now = Date.now();
      if (now - lastMembershipRefresh.current < 6e4) return;
      lastMembershipRefresh.current = now;
      void loadMemberships().then((rows) => {
        setMemberships(rows.filter((m) => m.status !== "suspended" && m.status !== "pending"));
      }).catch(() => {
      });
    };
    window.addEventListener("focus", onFocus);
    return () => window.removeEventListener("focus", onFocus);
  }, [user]);
  const setCurrentOrganization = useCallback((org) => {
    selectOrganization(org);
  }, [selectOrganization]);
  const setCurrentBranch = useCallback((branch) => {
    if (!user) return;
    setCurrentBranchState(branch);
    if (currentOrganization) {
      writeStored(branchStorageKey(user.id, currentOrganization.id), branch?.id ?? null);
    }
    clearCache();
  }, [user, currentOrganization]);
  useEffect(() => {
    if (!user || !currentOrganization || branches.length === 0 || currentBranch) return;
    const stored = readStored(branchStorageKey(user.id, currentOrganization.id));
    const match = branches.find((b) => b.id === stored);
    if (match) setCurrentBranchState(match);
  }, [user, currentOrganization, branches, currentBranch]);
  // Platform-level organization management is the only capability the
  // platform_admin flag may grant without an org membership — it mirrors the
  // backend, where /api/organizations lists every org for platform admins.
  // Org-scoped permissions (edit/delete org, branches, staff, finance) always
  // require a real membership role in the selected organization.
  const PLATFORM_ONLY_CAPABILITIES = new Set(["organizations.view", "organizations.create"]);
  const hasPermission = useCallback((permission) => {
    if (user?.platformAdmin && PLATFORM_ONLY_CAPABILITIES.has(permission)) return true;
    const role = resolveOrgRole(memberships, currentOrganization?.id);
    return roleHas(role, permission);
  }, [memberships, currentOrganization, user]);
  const switchOrganization = useCallback((orgId) => {
    const org = organizations.find((o) => o.id === orgId);
    if (org) selectOrganization(org);
  }, [organizations, selectOrganization]);
  const switchBranch = useCallback((branchId) => {
    const branch = branches.find((b) => b.id === branchId);
    if (branch) setCurrentBranch(branch);
  }, [branches, setCurrentBranch]);
  const retryOrganizationContext = useCallback(() => {
    setReloadNonce((n) => n + 1);
  }, []);
  const value = {
    currentOrganization,
    currentBranch,
    organizations,
    branches,
    memberships,
    setCurrentOrganization,
    setCurrentBranch,
    isLoading: isLoading || authLoading,
    loadError,
    retryOrganizationContext,
    hasPermission,
    switchOrganization,
    switchBranch
  };
  return <OrganizationContext.Provider value={value}>
      {children}
    </OrganizationContext.Provider>;
};
const useOrganization = () => {
  const context = useContext(OrganizationContext);
  if (!context) {
    throw new Error("useOrganization must be used within OrganizationProvider");
  }
  return context;
};
export {
  OrganizationProvider,
  mapBranch,
  mapOrg,
  useOrganization
};
