import { auth } from "./firebase";
const API_BASE = import.meta.env.VITE_API_BASE_URL ?? (import.meta.env.DEV ? "http://localhost:8090" : "");
class ApiError extends Error {
  status;
  constructor(status, message) {
    super(message);
    this.name = "ApiError";
    this.status = status;
  }
}
async function token() {
  const user = auth?.currentUser;
  return user ? user.getIdToken() : null;
}
function tenantHeaders(scope) {
  const headers = {};
  let orgId = scope?.orgId;
  if (!orgId && auth?.currentUser) {
    try {
      orgId = window.localStorage.getItem(`gympro:org:${auth.currentUser.uid}`);
    } catch {
    }
  }
  if (orgId) headers["X-Org-Id"] = orgId;
  const branchId = scope?.branchId ?? void 0;
  if (branchId) headers["X-Branch-Id"] = branchId;
  return headers;
}
async function api(path, options = {}) {
  const { method = "GET", body, scope } = options;
  const headers = { "Content-Type": "application/json" };
  const t = await token();
  if (t) headers["Authorization"] = `Bearer ${t}`;
  Object.assign(headers, tenantHeaders(scope));
  const payload = body === undefined
    ? undefined
    : typeof body === "string" ? body : JSON.stringify(body);
  let res;
  try {
    res = await fetch(`${API_BASE}${path}`, {
      method,
      headers,
      body: payload,
      signal: options.signal ?? AbortSignal.timeout(20000)
    });
  } catch (err) {
    // Network failure, DNS, CORS rejection or timeout all surface here as a
    // TypeError/DOMException — never an HTTP status. Normalize to status 0 so
    // callers can distinguish "server unreachable" from real HTTP errors.
    const timedOut = err?.name === "TimeoutError" || err?.name === "AbortError";
    throw new ApiError(0, timedOut
      ? "The server took too long to respond. Please try again."
      : "Cannot reach the GymPro server. Check your connection and try again.");
  }
  if (!res.ok) {
    let message = `API ${res.status}`;
    try {
      const err = await res.json();
      if (err?.message) message = err.message;
    } catch {
    }
    throw new ApiError(res.status, message);
  }
  if (res.status === 204) return void 0;
  return res.json();
}
export {
  ApiError,
  api
};
