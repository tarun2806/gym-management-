package com.gympro.api.auth;

import com.gympro.api.model.OrganizationMembership;
import com.gympro.api.repository.BranchRepository;
import com.gympro.api.repository.OrganizationRepository;
import com.gympro.api.repository.OrganizationSubscriptionRepository;
import com.gympro.api.subscription.SubscriptionService;
import com.gympro.api.repository.OrganizationMembershipRepository;
import com.gympro.api.security.AppUserPrincipal;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.server.ResponseStatusException;

import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * Resolves the caller's org/branch context from the X-Org-Id / X-Branch-Id
 * headers and enforces membership-based authorization for every business API.
 * This is the server-side equivalent of the Firestore rules' org checks.
 */
@Service
public class OrgContextService {

    private final OrganizationMembershipRepository membershipRepository;
    private final BranchRepository branchRepository;
    private final OrganizationRepository organizationRepository;
    private final OrganizationSubscriptionRepository subscriptionRepository;
    private final SubscriptionService subscriptionService;

    public OrgContextService(OrganizationMembershipRepository membershipRepository,
                             BranchRepository branchRepository,
                             OrganizationRepository organizationRepository,
                             OrganizationSubscriptionRepository subscriptionRepository,
                             SubscriptionService subscriptionService) {
        this.membershipRepository = membershipRepository;
        this.branchRepository = branchRepository;
        this.organizationRepository = organizationRepository;
        this.subscriptionRepository = subscriptionRepository;
        this.subscriptionService = subscriptionService;
    }

    public AppUserPrincipal principal() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof AppUserPrincipal p)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Not authenticated");
        }
        return p;
    }

    /**
     * Deterministic role precedence when a user holds multiple memberships in one org.
     * Organization membership roles only — platform_admin is a users-table flag,
     * never a membership role, so it has no rank here.
     */
    private static final Map<String, Integer> ROLE_RANK = Map.of(
            "org_owner", 1, "org_admin", 2, "branch_manager", 3,
            "staff", 4, "trainer", 5, "member", 6);

    /**
     * Active membership for the requested org, or 403.
     * When the user holds several active memberships in the same org (e.g. staff
     * on branch A and trainer on branch B), resolution is deterministic:
     *  1. membership whose branch matches the X-Branch-Id header
     *  2. org-wide membership (null branch)
     *  3. highest-privilege role, then branch id for stability
     */
    public OrganizationMembership requireMembership(String orgId) {
        AppUserPrincipal p = principal();
        String branchHeader = currentBranchHeader();
        return p.memberships().stream()
                .filter(m -> m.organizationId().equals(orgId) && "active".equals(m.status()))
                .min(Comparator
                        .comparingInt((AppUserPrincipal.OrgMembershipView m) ->
                                branchHeader != null && branchHeader.equals(m.branchId()) ? 0 : 1)
                        .thenComparingInt(m -> m.branchId() == null ? 0 : 1)
                        .thenComparingInt(m -> ROLE_RANK.getOrDefault(m.role(), 99))
                        .thenComparing(m -> m.branchId() == null ? "" : m.branchId()))
                .map(m -> toEntity(m, orgId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN, "Not a member of this organization"));
    }

    private String currentBranchHeader() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            return attrs.getRequest().getHeader("X-Branch-Id");
        }
        return null;
    }

    /** Roles allowed to read organization-wide management data. */
    public static final String[] BACKOFFICE_ROLES = {
            "org_owner", "org_admin", "branch_manager", "staff", "trainer"
    };

    /**
     * Require an active membership with a back-office role — i.e. everyone
     * except {@code member}. Used for organization-wide read endpoints
     * (member lists, payments, invoices, payroll, expenses, equipment, …)
     * that a member must never see. Member self-service data is served by
     * the /api/me/* endpoints instead.
     */
    /** Front-desk operations: members, trainers, attendance, classes, equipment/inventory. */
    public static final String[] OPS_ROLES = {
            "org_owner", "org_admin", "branch_manager", "staff"
    };

    /** Organization finances: payments, invoices, expenses, payroll, revenue. */
    public static final String[] FINANCE_ROLES = {
            "org_owner", "org_admin"
    };

    /** Workout/diet plan management (mirrors frontend workouts|diet capabilities). */
    public static final String[] PLAN_ROLES = {
            "org_owner", "org_admin", "branch_manager", "trainer"
    };

    /** Gym configuration (mirrors frontend settings.gym capability). */
    public static final String[] SETTINGS_ROLES = {
            "org_owner", "org_admin", "branch_manager"
    };

    /** Membership plan catalog management (mirrors frontend plans capability). */
    public static final String[] PLAN_ADMIN_ROLES = {
            "org_owner", "org_admin", "branch_manager"
    };

    public OrganizationMembership requireBackoffice(String orgId) {
        return requireRole(orgId, BACKOFFICE_ROLES);
    }

    public OrganizationMembership requireOps(String orgId) {
        return requireRole(orgId, OPS_ROLES);
    }

    public OrganizationMembership requireFinance(String orgId) {
        return requireRole(orgId, FINANCE_ROLES);
    }

    public OrganizationMembership requirePlanRoles(String orgId) {
        return requireRole(orgId, PLAN_ROLES);
    }

    public OrganizationMembership requireSettings(String orgId) {
        return requireRole(orgId, SETTINGS_ROLES);
    }

    public OrganizationMembership requirePlanAdmin(String orgId) {
        return requireRole(orgId, PLAN_ADMIN_ROLES);
    }

    /** Require membership with one of the allowed roles. */
    public OrganizationMembership requireRole(String orgId, String... roles) {
        OrganizationMembership m = requireMembership(orgId);
        for (String r : roles) {
            if (r.equals(m.getRole())) {
                checkOrgStanding(orgId);
                return m;
            }
        }
        throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Insufficient permissions");
    }

    /**
     * Subscription/suspension gate for paid gym-management operations.
     * Runs only for back-office roles (members never reach requireRole).
     * Orgs with no subscription row are grandfathered as entitled.
     * Billing/renewal endpoints do not use requireRole, so owners retain
     * access to restore an expired subscription.
     */
    private void checkOrgStanding(String orgId) {
        organizationRepository.findById(orgId).ifPresent(o -> {
            if ("suspended".equals(o.getStatus())) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "organization_suspended");
            }
        });
        subscriptionRepository.findByOrganizationId(orgId).ifPresent(s -> {
            String eff = subscriptionService.effectiveStatus(s, java.time.Instant.now());
            if ("SUSPENDED".equals(eff)) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "organization_suspended");
            }
            if (!subscriptionService.hasEntitlement(orgId)) {
                throw new ResponseStatusException(HttpStatus.PAYMENT_REQUIRED, "subscription_expired");
            }
        });
    }

    /**
     * Resolves the effective branch for a write. Branch-scoped memberships are
     * pinned to their own branch; org-wide memberships may target any branch
     * that belongs to the organization. Client-supplied branch ids are never
     * trusted without validation.
     */
    public String resolveBranchId(String orgId, OrganizationMembership m, Object requested) {
        String req = requested != null ? requested.toString() : null;
        if (m.getBranchId() != null) {
            if (req != null && !req.equals(m.getBranchId())) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Branch access denied");
            }
            return m.getBranchId();
        }
        if (req == null) return null;
        boolean valid = branchRepository.findByOrganizationId(orgId).stream()
                .anyMatch(b -> b.getId().equals(req));
        if (!valid) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown branch for organization");
        }
        return req;
    }

    /**
     * Returns the branch id a read must be restricted to, or null for
     * org-wide visibility. Branch-scoped memberships only see their branch;
     * org-wide memberships (null branchId) see the whole organization.
     */
    public String readBranchScope(OrganizationMembership m) {
        return m.getBranchId();
    }

    /** True when the entity's branch is visible to this membership. */
    public boolean canSeeBranch(OrganizationMembership m, String entityBranchId) {
        return m.getBranchId() == null
                || (entityBranchId != null && entityBranchId.equals(m.getBranchId()));
    }

    /**
     * Organization-local timezone for date boundaries (attendance "today",
     * dashboard daily totals, expiry math). Falls back to Asia/Kolkata —
     * the documented default — when unset or invalid.
     */
    public java.time.ZoneId orgZone(String orgId) {
        return organizationRepository.findById(orgId)
                .map(o -> {
                    try {
                        return java.time.ZoneId.of(
                                o.getTimezone() != null && !o.getTimezone().isBlank()
                                        ? o.getTimezone() : "Asia/Kolkata");
                    } catch (java.time.DateTimeException e) {
                        return java.time.ZoneId.of("Asia/Kolkata");
                    }
                })
                .orElse(java.time.ZoneId.of("Asia/Kolkata"));
    }

    private OrganizationMembership toEntity(AppUserPrincipal.OrgMembershipView v, String orgId) {
        OrganizationMembership m = new OrganizationMembership();
        m.setOrganizationId(v.organizationId());
        m.setBranchId(v.branchId());
        m.setRole(v.role());
        m.setStatus(v.status());
        m.setUserId(principal().uid());
        return m;
    }
}
