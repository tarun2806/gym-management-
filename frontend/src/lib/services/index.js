import { api } from "../api";
import { cached, invalidate } from "../cache";
const LIST_TTL_MS = 6e4;
const scopeKey = (prefix, scope) => `${prefix}:${scope?.orgId ?? "all"}:${scope?.branchId ?? "all"}`;
const invalidateAll = (prefix) => invalidate(`${prefix}:`);
const asEntity = (row) => ({ id: String(row.id), ...row });
const toScope = (scope) => scope ? { orgId: scope.orgId ?? void 0, branchId: scope.branchId ?? void 0 } : void 0;
const memberService = {
  list: (scope) => cached(scopeKey("members", scope), LIST_TTL_MS, async () => {
    const rows = await api("/api/members", { scope: toScope(scope) });
    return rows.map(asEntity);
  }),
  listActive: (scope) => cached(scopeKey("members:active", scope), LIST_TTL_MS, async () => {
    const rows = await api("/api/members/active", { scope: toScope(scope) });
    return rows.map(asEntity);
  }),
  count: async (scope) => {
    const rows = await api("/api/members", { scope: toScope(scope) });
    return rows.length;
  },
  create: async (scope, data) => {
    const row = await api("/api/members", {
      method: "POST",
      scope: toScope(scope),
      body: {
        join_date: (/* @__PURE__ */ new Date()).toISOString().split("T")[0],
        ...data
      }
    });
    invalidateAll("members");
    return String(row.id);
  },
  update: async (scope, id, data) => {
    await api(`/api/members/${id}`, { method: "PUT", scope: toScope(scope), body: data });
    invalidateAll("members");
  },
  remove: async (scope, id) => {
    await api(`/api/members/${id}`, { method: "DELETE", scope: toScope(scope) });
    invalidateAll("members");
  },
  lookup: (scope, q) => api(`/api/members/lookup?q=${encodeURIComponent(q)}`, { scope: toScope(scope) }),
  subscribe: (scope, id, data) => api(`/api/members/${id}/subscription`, {
    method: "POST", scope: toScope(scope), body: data
  }),
  suspend: (scope, id, reason) => api(`/api/members/${id}/suspend`, {
    method: "POST", scope: toScope(scope), body: { reason }
  }),
  reactivate: (scope, id) => api(`/api/members/${id}/reactivate`, {
    method: "POST", scope: toScope(scope), body: {}
  }),
  unmapped: (scope) => api("/api/members/unmapped", { scope: toScope(scope) })
};
const trainerService = {
  list: (scope) => cached(scopeKey("trainers", scope), LIST_TTL_MS, async () => {
    const rows = await api("/api/trainers", { scope: toScope(scope) });
    return rows.map(asEntity);
  }),
  create: async (scope, data) => {
    const row = await api("/api/trainers", {
      method: "POST",
      scope: toScope(scope),
      body: data
    });
    invalidateAll("trainers");
    return String(row.id);
  },
  update: async (scope, id, data) => {
    await api(`/api/trainers/${id}`, { method: "PUT", scope: toScope(scope), body: data });
    invalidateAll("trainers");
  },
  remove: async (scope, id) => {
    await api(`/api/trainers/${id}`, { method: "DELETE", scope: toScope(scope) });
    invalidateAll("trainers");
  }
};
const classService = {
  list: (scope) => cached(scopeKey("classes", scope), LIST_TTL_MS, async () => {
    const rows = await api("/api/classes", { scope: toScope(scope) });
    return rows.map(asEntity);
  }),
  create: async (scope, data) => {
    const row = await api("/api/classes", {
      method: "POST",
      scope: toScope(scope),
      body: { enrolled: 0, ...data }
    });
    invalidateAll("classes");
    return String(row.id);
  },
  update: async (scope, id, data) => {
    await api(`/api/classes/${id}`, { method: "PUT", scope: toScope(scope), body: data });
    invalidateAll("classes");
  },
  remove: async (scope, id) => {
    await api(`/api/classes/${id}`, { method: "DELETE", scope: toScope(scope) });
    invalidateAll("classes");
  }
};
const attendanceService = {
  /** Records checked in today, newest first. */
  listToday: async (scope) => {
    const rows = await api("/api/attendance", {
      scope: toScope(scope)
    });
    return rows.map(asEntity);
  },
  /** True when the member already has an open (not checked-out) session today. */
  hasOpenSessionToday: async (scope, memberId) => {
    const rows = await attendanceService.listToday(scope);
    return rows.some((r) => r.member_id === memberId && !r.check_out);
  },
  /** Check-in via the dedicated endpoint — server enforces the open-session rule. */
  create: async (scope, data) => {
    const row = await api("/api/attendance/check-in", {
      method: "POST",
      scope: toScope(scope),
      body: data
    });
    return String(row.id);
  },
  checkOut: (id, scope) => api(`/api/attendance/${id}/check-out`, { method: "POST", scope: toScope(scope) })
};
const PAYMENT_PAGE_SIZE = 50;
const paymentService = {
  list: async (scope, pageSize = PAYMENT_PAGE_SIZE) => {
    const rows = await api(
      `/api/payments?page=0&size=${pageSize}`,
      { scope: toScope(scope) }
    );
    return rows.map(asEntity);
  },
  /** Offset-paginated payments. Kept for signature compatibility. */
  listPage: async (scope, _lastDoc, pageSize = PAYMENT_PAGE_SIZE) => {
    const rows = await paymentService.list(scope, pageSize);
    return {
      rows,
      lastSnapshot: null,
      hasMore: rows.length === pageSize
    };
  },
  create: async (scope, data) => {
    const row = await api("/api/payments", {
      method: "POST",
      scope: toScope(scope),
      body: data
    });
    return String(row.id);
  },
  verify: (scope, id, transactionRef) => api(`/api/payments/${id}/verify`, {
    method: "POST", scope: toScope(scope), body: { transaction_ref: transactionRef }
  }),
  cancel: (scope, id, reason) => api(`/api/payments/${id}/cancel`, {
    method: "POST", scope: toScope(scope), body: { reason }
  }),
  summary: (scope) => api("/api/payments/summary", { scope: toScope(scope) })
};
const financeService = {
  summary: (scope, { from, to, branchId } = {}) => {
    const q = new URLSearchParams();
    if (from) q.set("from", from);
    if (to) q.set("to", to);
    if (branchId) q.set("branch_id", branchId);
    const qs = q.toString();
    return api(`/api/finance/summary${qs ? `?${qs}` : ""}`, { scope: toScope(scope) });
  },
  pl: (scope, { from, to, branchId } = {}) => {
    const q = new URLSearchParams({ from, to });
    if (branchId) q.set("branch_id", branchId);
    return api(`/api/finance/pl?${q}`, { scope: toScope(scope) });
  },
  employees: (scope, { q, type, branchId } = {}) => {
    const params = new URLSearchParams();
    if (q) params.set("q", q);
    if (type) params.set("type", type);
    if (branchId) params.set("branch_id", branchId);
    const qs = params.toString();
    return api(`/api/finance/employees${qs ? `?${qs}` : ""}`, { scope: toScope(scope) });
  }
};
const equipmentService = {
  list: (scope) => cached(scopeKey("equipment", scope), LIST_TTL_MS, async () => {
    const rows = await api("/api/equipment", { scope: toScope(scope) });
    return rows.map(asEntity);
  }),
  create: async (scope, data) => {
    const row = await api("/api/equipment", {
      method: "POST",
      scope: toScope(scope),
      body: data
    });
    invalidateAll("equipment");
    return String(row.id);
  },
  update: async (scope, id, data) => {
    await api(`/api/equipment/${id}`, { method: "PUT", scope: toScope(scope), body: data });
    invalidateAll("equipment");
  },
  remove: async (scope, id) => {
    await api(`/api/equipment/${id}`, { method: "DELETE", scope: toScope(scope) });
    invalidateAll("equipment");
  }
};
const memberInviteService = {
  list: (scope, params) => {
    const q = new URLSearchParams();
    if (params?.group) q.set("group", params.group);
    if (params?.role) q.set("role", params.role);
    const qs = q.toString();
    return api(`/api/member-invitations${qs ? `?${qs}` : ""}`, { scope: toScope(scope) });
  },
  create: (scope, memberId) => api("/api/member-invitations", {
    method: "POST",
    scope: toScope(scope),
    body: { member_id: memberId }
  }),
  revoke: (scope, id) => api(`/api/member-invitations/${id}/revoke`, {
    method: "POST",
    scope: toScope(scope)
  }),
  link: (scope, id) => api(`/api/member-invitations/${id}/link`, {
    scope: toScope(scope)
  }),
  preview: (token) => api("/api/member-invitations/preview", {
    method: "POST",
    body: { token }
  }),
  createAccount: (scope, data) => api("/api/member-invitations", {
    method: "POST",
    scope: toScope(scope),
    body: data
  }),
  resend: (scope, id) => api(`/api/member-invitations/${id}/resend`, {
    method: "POST",
    scope: toScope(scope),
    body: {}
  })
};
const subscriptionService = {
  mine: () => api("/api/me/subscription"),
  plans: () => api("/api/subscription/plans"),
  checkout: (planId) => api("/api/subscription/checkout", { method: "POST", body: { plan_id: planId } }),
  verify: (payload) => api("/api/subscription/verify", { method: "POST", body: payload })
};

const platformService = {
  metrics: () => api("/api/platform/metrics"),
  organizations: () => api("/api/platform/organizations"),
  organization: (id) => api(`/api/platform/organizations/${id}`),
  suspendOrg: (id, reason) => api(`/api/platform/organizations/${id}/suspend`, { method: "POST", body: { reason } }),
  reactivateOrg: (id) => api(`/api/platform/organizations/${id}/reactivate`, { method: "POST" }),
  plans: () => api("/api/platform/subscription-plans"),
  createPlan: (data) => api("/api/platform/subscription-plans", { method: "POST", body: data }),
  updatePlan: (id, data) => api(`/api/platform/subscription-plans/${id}`, { method: "PUT", body: data }),
  activationKeys: () => api("/api/platform/activation-keys"),
  createActivationKey: (label) => api("/api/platform/activation-keys", { method: "POST", body: { label } }),
  revokeActivationKey: (id) => api(`/api/platform/activation-keys/${id}/revoke`, { method: "POST" }),
  enquiryStats: () => api("/api/platform/enquiries/stats"),
  enquiries: ({ status, q, page = 0, size = 20 } = {}) => {
    const params = new URLSearchParams({ page: String(page), size: String(size) });
    if (status) params.set("status", status);
    if (q && q.trim()) params.set("q", q.trim());
    return api(`/api/platform/enquiries?${params}`);
  },
  enquiry: (id) => api(`/api/platform/enquiries/${id}`),
  updateEnquiry: (id, data) => api(`/api/platform/enquiries/${id}`, { method: "PATCH", body: data }),
  markEnquiryContacted: (id) => api(`/api/platform/enquiries/${id}/mark-contacted`, { method: "POST" }),
  convertEnquiry: (id) => api(`/api/platform/enquiries/${id}/convert`, { method: "POST" }),
  activationRequestStats: () => api("/api/platform/activation-requests/stats"),
  activationRequests: ({ status, q, page = 0, size = 20 } = {}) => {
    const params = new URLSearchParams();
    if (status) params.set("status", status);
    if (q) params.set("q", q);
    params.set("page", page);
    params.set("size", size);
    return api(`/api/platform/activation-requests?${params}`);
  },
  activationRequest: (id) => api(`/api/platform/activation-requests/${id}`),
  updateActivationRequest: (id, data) => api(`/api/platform/activation-requests/${id}`, { method: "PATCH", body: data }),
  markActivationRequestContacted: (id) => api(`/api/platform/activation-requests/${id}/mark-contacted`, { method: "POST" }),
  issueActivationKey: (id) => api(`/api/platform/activation-requests/${id}/issue-key`, { method: "POST" }),
  markActivationKeySent: (id) => api(`/api/platform/activation-requests/${id}/mark-key-sent`, { method: "POST" })
};

const planService = {
  list: (scope) => cached(scopeKey("plans", scope), LIST_TTL_MS, async () => {
    const rows = await api("/api/membership-plans", { scope: toScope(scope) });
    return rows.map(asEntity);
  }),
  catalog: (scope) => api("/api/membership-plans/catalog", { scope: toScope(scope) }),
  create: async (scope, data) => {
    const row = await api("/api/membership-plans", {
      method: "POST",
      scope: toScope(scope),
      body: data
    });
    invalidateAll("plans");
    return String(row.id);
  },
  update: async (scope, id, data) => {
    await api(`/api/membership-plans/${id}`, { method: "PUT", scope: toScope(scope), body: data });
    invalidateAll("plans");
  },
  remove: async (scope, id) => {
    await api(`/api/membership-plans/${id}`, { method: "DELETE", scope: toScope(scope) });
    invalidateAll("plans");
  }
};
const planTemplateService = {
  list: (scope) => api("/api/membership-plan-templates", { scope: toScope(scope) }),
  importTemplate: async (scope, id) => {
    const row = await api(`/api/membership-plan-templates/${id}/import`, {
      method: "POST",
      scope: toScope(scope)
    });
    invalidateAll("plans");
    return String(row.id);
  }
};
const memberPortalService = {
  member: () => api("/api/me/member"),
  attendance: (page = 0, from, to) => {
    const params = new URLSearchParams({ page: String(page) });
    if (from) params.set("from", from);
    if (to) params.set("to", to);
    return api(`/api/me/attendance?${params}`);
  },
  payments: (page = 0) => api(`/api/me/payments?page=${page}`),
  invoices: () => api("/api/me/invoices"),
  workoutPlans: () => api("/api/me/workout-plans"),
  dietPlans: () => api("/api/me/diet-plans"),
  classes: () => api("/api/me/classes"),
  classBookings: () => api("/api/me/class-bookings"),
  membership: () => api("/api/me/membership"),
  purchase: (data) => api("/api/me/membership/purchase", { method: "POST", body: data }),
  bookClass: (classId) => api(`/api/me/class-bookings/${classId}/book`, { method: "POST" }),
  cancelBooking: (bookingId) => api(`/api/me/class-bookings/${bookingId}/cancel`, { method: "POST" })
};
const trainerPortalService = {
  profile: (scope) => api("/api/me/trainer", { scope: toScope(scope) }),
  claim: (scope) => api("/api/me/trainer/claim", { method: "POST", scope: toScope(scope) }),
  clients: (scope) => api("/api/me/trainer/clients", { scope: toScope(scope) }),
  plans: (scope) => api("/api/me/trainer/plans", { scope: toScope(scope) }),
  sessions: (scope) => api("/api/me/trainer/sessions", { scope: toScope(scope) }),
  classes: (scope) => api("/api/me/trainer/classes", { scope: toScope(scope) })
};
export {
  PAYMENT_PAGE_SIZE,
  attendanceService,
  classService,
  equipmentService,
  financeService,
  memberInviteService,
  memberPortalService,
  memberService,
  paymentService,
  planService,
  planTemplateService,
  platformService,
  subscriptionService,
  trainerPortalService,
  trainerService
};
