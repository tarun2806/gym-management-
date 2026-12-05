import { MANAGEMENT_ROLES, resolveOrgRole } from "./permissions";

/**
 * Decide where "/" should send an authenticated user.
 *
 * Returns one of:
 *   "unavailable"    — Firebase auth succeeded but the backend profile could
 *                      not be fetched; the caller must show a retry state and
 *                      must NOT guess a role (this is what previously dumped
 *                      platform admins onto the Member Portal).
 *   "platform"       — platform_admin flag set with no org-scoped membership role.
 *   "dashboard"      — management role resolved from the selected org.
 *   "member_portal"  — member or unresolved membership; the portal itself
 *                      reports "no linked member record" explicitly.
 */
const resolveHomeTarget = ({ user, memberships, orgId }) => {
  if (user?.profileError) return "unavailable";
  const isPlatformAdmin = user?.platformAdmin === true || user?.role === "platform_admin";
  const role = resolveOrgRole(memberships, orgId);
  // platform_admin is platform-level authority, never an org role: only a
  // real membership role may route to a tenant dashboard.
  if (role == null && isPlatformAdmin) return "platform";
  return role && MANAGEMENT_ROLES.has(role) ? "dashboard" : "member_portal";
};

export { resolveHomeTarget };
