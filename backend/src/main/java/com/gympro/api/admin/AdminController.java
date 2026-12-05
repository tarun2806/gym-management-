package com.gympro.api.admin;

import com.gympro.api.auth.OrgContextService;
import com.gympro.api.model.OrganizationMembership;
import com.gympro.api.model.User;
import com.gympro.api.repository.OrganizationMembershipRepository;
import com.gympro.api.repository.OrganizationRepository;
import com.gympro.api.model.SystemLog;
import com.gympro.api.repository.SystemLogRepository;
import com.gympro.api.repository.UserRepository;
import com.gympro.api.security.AppUserPrincipal;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Org-scoped user/member administration. Membership role changes go through
 * organization_memberships (the authoritative source) — never self-service.
 */
@RestController
@RequestMapping("/api/admin")
public class AdminController {

    private final UserRepository userRepository;
    private final OrganizationMembershipRepository membershipRepository;
    private final SystemLogRepository systemLogRepository;
    private final OrganizationRepository organizationRepository;
    private final OrgContextService orgContext;

    public AdminController(UserRepository userRepository,
                           OrganizationMembershipRepository membershipRepository,
                           SystemLogRepository systemLogRepository,
                           OrganizationRepository organizationRepository,
                           OrgContextService orgContext) {
        this.userRepository = userRepository;
        this.membershipRepository = membershipRepository;
        this.systemLogRepository = systemLogRepository;
        this.organizationRepository = organizationRepository;
        this.orgContext = orgContext;
    }

    /** List memberships (staff roster) for the org — owner/admin/manager. */
    @GetMapping("/memberships")
    public List<OrganizationMembership> memberships(@RequestHeader("X-Org-Id") String orgId) {
        orgContext.requireRole(orgId, "org_owner", "org_admin", "branch_manager");
        return membershipRepository.findByOrganizationId(orgId);
    }

    /** Org-assignable roles only — platform_admin can never be granted here. */
    private static final List<String> ASSIGNABLE_ROLES = List.of(
            "org_owner", "org_admin", "branch_manager", "staff", "trainer", "member");

    /** Change a member's org role — owner only for elevated roles. */
    @PatchMapping("/memberships/{membershipId}/role")
    @Transactional
    public OrganizationMembership setRole(@RequestHeader("X-Org-Id") String orgId,
                                          @PathVariable String membershipId,
                                          @RequestBody Map<String, Object> body) {
        String newRole = String.valueOf(body.getOrDefault("role", ""));
        if (!ASSIGNABLE_ROLES.contains(newRole)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "role must be one of " + ASSIGNABLE_ROLES);
        }
        OrganizationMembership caller = orgContext.requireRole(orgId, "org_owner", "org_admin");
        // Elevated roles (owner/admin) can only be granted by the org owner.
        if (List.of("org_owner", "org_admin").contains(newRole)
                && !"org_owner".equals(caller.getRole())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only the owner can grant elevated roles");
        }

        OrganizationMembership m = membershipRepository.findById(membershipId)
                .filter(x -> x.getOrganizationId().equals(orgId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        // Elevated current roles can only be changed by the org owner — an
        // org_admin must not demote the owner or another admin.
        assertCanModifyElevated(caller, m);
        // Last-owner protection: the final active owner cannot be demoted.
        if ("org_owner".equals(m.getRole()) && !"org_owner".equals(newRole)) {
            assertNotLastActiveOwner(orgId, m);
        }
        String oldRole = m.getRole();
        m.setRole(newRole);
        OrganizationMembership saved = membershipRepository.save(m);
        audit(orgId, "membership.role_changed", membershipId,
                "role " + oldRole + " -> " + newRole);
        return saved;
    }

    /** org_admin must never modify a membership that currently holds an elevated role. */
    private void assertCanModifyElevated(OrganizationMembership caller, OrganizationMembership target) {
        if (List.of("org_owner", "org_admin").contains(target.getRole())
                && !"org_owner".equals(caller.getRole())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Only the owner can change an admin or owner membership");
        }
    }

    /** Same protection at user granularity: an org_admin cannot suspend/delete
     *  or rewrite the profile of a user who holds an elevated membership here. */
    private void assertCanManageUser(String orgId, OrganizationMembership caller, String userId) {
        if ("org_owner".equals(caller.getRole())) return;
        boolean targetElevated = membershipRepository.findByOrganizationId(orgId).stream()
                .anyMatch(x -> x.getUserId().equals(userId)
                        && List.of("org_owner", "org_admin").contains(x.getRole()));
        if (targetElevated) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Only the owner can manage an admin or owner user");
        }
    }

    private void audit(String orgId, String action, String targetId, String detail) {
        SystemLog log = new SystemLog();
        log.setId(UUID.randomUUID().toString());
        log.setOrgId(orgId);
        log.setLevel("info");
        log.setAction(action);
        log.setMessage(detail);
        log.setTargetType("membership");
        log.setTargetId(targetId);
        log.setUserId(orgContext.principal().uid());
        log.setCreatedAt(Instant.now());
        systemLogRepository.save(log);
    }

    /** Suspend/reactivate a membership — owner/admin. */
    @PatchMapping("/memberships/{membershipId}/status")
    @Transactional
    public OrganizationMembership setStatus(@RequestHeader("X-Org-Id") String orgId,
                                            @PathVariable String membershipId,
                                            @RequestBody Map<String, Object> body) {
        OrganizationMembership caller = orgContext.requireRole(orgId, "org_owner", "org_admin");
        OrganizationMembership m = membershipRepository.findById(membershipId)
                .filter(x -> x.getOrganizationId().equals(orgId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        assertCanModifyElevated(caller, m);
        String status = String.valueOf(body.getOrDefault("status", ""));
        if (!List.of("active", "suspended", "pending", "deactivated").contains(status)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "invalid status");
        }
        // Last-owner protection: the final active owner cannot be suspended.
        if (!"active".equals(status)) {
            assertNotLastActiveOwner(orgId, m);
        }
        m.setStatus(status);
        return membershipRepository.save(m);
    }

    /**
     * Decision A (require_one): every org must keep ≥1 active org_owner.
     * Blocks demotion/suspension/deactivation/removal of the final owner.
     */
    private void assertNotLastActiveOwner(String orgId, OrganizationMembership target) {
        if (!"org_owner".equals(target.getRole()) || !"active".equals(target.getStatus())) return;
        // Serialize all owner-mutating operations on the org row so two
        // concurrent requests cannot both observe "another owner exists".
        organizationRepository.findByIdForUpdate(orgId);
        long otherOwners = membershipRepository.findByOrganizationId(orgId).stream()
                .filter(x -> "org_owner".equals(x.getRole())
                        && "active".equals(x.getStatus())
                        && !x.getUserId().equals(target.getUserId()))
                .count();
        if (otherOwners == 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Cannot remove the last active owner — transfer ownership first");
        }
    }

    /**
     * Decision B (org_deactivate): remove a user from THIS org only.
     * Deactivates their membership(s) here — the global User record, Firebase
     * account and memberships in other orgs are untouched. Reactivation goes
     * through PATCH /memberships/{id}/status back to "active".
     */
    @PostMapping("/users/{userId}/deactivate")
    @Transactional
    public Map<String, Object> deactivateUser(@RequestHeader("X-Org-Id") String orgId,
                                              @PathVariable String userId) {
        OrganizationMembership caller = orgContext.requireRole(orgId, "org_owner", "org_admin");
        assertCanManageUser(orgId, caller, userId);
        List<OrganizationMembership> targets = membershipRepository.findByOrganizationId(orgId).stream()
                .filter(x -> x.getUserId().equals(userId) && "active".equals(x.getStatus()))
                .toList();
        if (targets.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "no active membership in this organization");
        }
        for (OrganizationMembership m : targets) {
            assertNotLastActiveOwner(orgId, m);
            m.setStatus("deactivated");
            membershipRepository.save(m);
        }
        audit(orgId, "membership.user_deactivated", userId,
                "user=" + userId + " memberships=" + targets.size());
        return Map.of("user_id", userId, "deactivated", targets.size());
    }

    /**
     * Ownership transfer (Decision A.5): current owner hands org_owner to an
     * active member of this org and steps down to org_admin — atomically, so
     * the org never lacks an owner.
     */
    @PostMapping("/ownership/transfer")
    @Transactional
    public Map<String, Object> transferOwnership(@RequestHeader("X-Org-Id") String orgId,
                                                 @RequestBody Map<String, Object> body) {
        AppUserPrincipal p = orgContext.principal();
        orgContext.requireRole(orgId, "org_owner"); // caller must be an owner
        // Lock the org row so transfers serialize against owner removals.
        organizationRepository.findByIdForUpdate(orgId);
        String targetUserId = str(body, "user_id");
        if (targetUserId == null || targetUserId.isBlank() || targetUserId.equals(p.uid())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a different user_id is required");
        }
        List<OrganizationMembership> orgMembers = membershipRepository.findByOrganizationId(orgId);
        OrganizationMembership target = orgMembers.stream()
                .filter(x -> x.getUserId().equals(targetUserId) && "active".equals(x.getStatus()))
                .findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "target has no active membership in this organization"));
        OrganizationMembership callerM = orgMembers.stream()
                .filter(x -> x.getUserId().equals(p.uid()))
                .findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN));

        // Promote first, then step down — the org always retains an owner.
        target.setRole("org_owner");
        membershipRepository.save(target);
        callerM.setRole("org_admin");
        membershipRepository.save(callerM);
        audit(orgId, "membership.ownership_transferred", target.getId(),
                "from=" + p.uid() + " to=" + targetUserId);
        return Map.of("organization_id", orgId, "new_owner", targetUserId);
    }

    /** True when the user holds any membership row in this org. */
    private boolean hasOrgMembership(String orgId, String userId) {
        return membershipRepository.findByOrganizationId(orgId).stream()
                .anyMatch(x -> x.getUserId().equals(userId));
    }

    /** User profile lookup — owner/admin only, org members only. Safe view (no credentials). */
    @GetMapping("/users/{userId}")
    public Map<String, Object> user(@RequestHeader("X-Org-Id") String orgId, @PathVariable String userId) {
        orgContext.requireRole(orgId, "org_owner", "org_admin");
        if (!hasOrgMembership(orgId, userId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "user not found");
        }
        return userView(userRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND)));
    }

    /** Safe serialization of a User — never exposes passwordHash or private state. */
    private static Map<String, Object> userView(User u) {
        Map<String, Object> row = new java.util.LinkedHashMap<>();
        row.put("id", u.getId());
        row.put("email", u.getEmail());
        row.put("username", u.getUsername());
        row.put("status", u.getStatus());
        row.put("email_verified", u.isEmailVerified());
        row.put("created_at", u.getCreatedAt());
        row.put("last_login_at", u.getLastLoginAt());
        return row;
    }

    /** All users in the org with their membership role — admin roster. */
    @GetMapping("/users")
    public List<Map<String, Object>> users(@RequestHeader("X-Org-Id") String orgId) {
        orgContext.requireRole(orgId, "org_owner", "org_admin");
        List<OrganizationMembership> memberships = membershipRepository.findByOrganizationId(orgId);
        Map<String, OrganizationMembership> byUser = memberships.stream()
                .collect(java.util.stream.Collectors.toMap(
                        OrganizationMembership::getUserId, m -> m, (a, b) -> a));
        return userRepository.findAllById(byUser.keySet()).stream()
                .map(u -> {
                    Map<String, Object> row = userView(u);
                    OrganizationMembership m = byUser.get(u.getId());
                    if (m != null) {
                        row.put("role", m.getRole());
                        row.put("membership_id", m.getId());
                        row.put("membership_status", m.getStatus());
                    }
                    return row;
                })
                .toList();
    }

    /** Attach a user to the org with a role (after Firebase Auth creation). */
    @PostMapping("/memberships")
    public OrganizationMembership addMember(@RequestHeader("X-Org-Id") String orgId,
                                            @RequestBody Map<String, Object> body) {
        OrganizationMembership caller = orgContext.requireRole(orgId, "org_owner", "org_admin");
        String userId = str(body, "user_id");
        String role = strOr(body, "role", "staff");
        if (!ASSIGNABLE_ROLES.contains(role)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "role must be one of " + ASSIGNABLE_ROLES);
        }
        if (userId == null || userId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "user_id is required");
        }
        // Only owners may grant elevated roles.
        if (List.of("org_owner", "org_admin").contains(role) && !"org_owner".equals(caller.getRole())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only the owner can assign elevated roles");
        }
        userRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "user not found"));
        String mid = userId + ":" + orgId;
        if (membershipRepository.existsById(mid)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "membership already exists — use the role endpoint to change it");
        }
        OrganizationMembership m = new OrganizationMembership();
        m.setId(mid);
        m.setOrganizationId(orgId);
        m.setUserId(userId);
        // Client-supplied branch is validated against the org and the caller's scope.
        m.setBranchId(orgContext.resolveBranchId(orgId, caller, body.get("branch_id")));
        m.setRole(role);
        m.setStatus("active");
        m.setJoinedAt(Instant.now());
        m.setInvitedBy(caller.getUserId());
        try {
            return membershipRepository.save(m);
        } catch (org.springframework.dao.DataIntegrityViolationException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "membership already exists — use the role endpoint to change it");
        }
    }

    /** Upsert a user profile (called after Firebase Auth account creation). */
    @PutMapping("/users/{userId}")
    public Map<String, Object> upsertUser(@RequestHeader("X-Org-Id") String orgId,
                           @PathVariable String userId,
                           @RequestBody Map<String, Object> body) {
        OrganizationMembership caller = orgContext.requireRole(orgId, "org_owner", "org_admin");
        assertCanManageUser(orgId, caller, userId);
        User existing = userRepository.findById(userId).orElse(null);
        // Creating a brand-new profile is allowed (onboarding flow); editing
        // an existing account requires the user to belong to this org —
        // otherwise an admin could rewrite another tenant's user profile.
        if (existing != null && !hasOrgMembership(orgId, userId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "user not found");
        }
        User u = existing != null ? existing : new User();
        if (existing == null) {
            u.setId(userId);
            u.setCreatedAt(Instant.now());
        }
        if (body.get("email") != null) u.setEmail(String.valueOf(body.get("email")));
        if (body.get("username") != null) u.setUsername(String.valueOf(body.get("username")));
        // email_verified is owned by FirebaseTokenFilter — never client-writable.
        if (body.get("status") != null) u.setStatus(str(body, "status"));
        if (body.get("preferences") != null) {
            try {
                u.setPreferences(new com.fasterxml.jackson.databind.ObjectMapper()
                        .writeValueAsString(body.get("preferences")));
            } catch (Exception ignored) { }
        }
        return userView(userRepository.save(u));
    }

    /** Suspend/reactivate a user account. */
    @PatchMapping("/users/{userId}/status")
    public Map<String, Object> setUserStatus(@RequestHeader("X-Org-Id") String orgId,
                              @PathVariable String userId,
                              @RequestBody Map<String, Object> body) {
        OrganizationMembership caller = orgContext.requireRole(orgId, "org_owner", "org_admin");
        assertCanManageUser(orgId, caller, userId);
        if (!hasOrgMembership(orgId, userId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "user not found");
        }
        User u = userRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        String status = str(body, "status");
        if (!List.of("active", "inactive", "suspended").contains(status)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "invalid status");
        }
        u.setStatus(status);
        return userView(userRepository.save(u));
    }

    /** Global account deletion — org_owner only, last-owner protected.
     *  Org-level removal should use POST /users/{id}/deactivate instead. */
    @DeleteMapping("/users/{userId}")
    @Transactional
    public org.springframework.http.ResponseEntity<Void> deleteUser(@RequestHeader("X-Org-Id") String orgId,
                                                                   @PathVariable String userId) {
        orgContext.requireRole(orgId, "org_owner");
        assertCanManageUser(orgId, orgContext.requireMembership(orgId), userId);
        List<OrganizationMembership> mine = membershipRepository.findByOrganizationId(orgId).stream()
                .filter(m -> m.getUserId().equals(userId))
                .toList();
        for (OrganizationMembership m : mine) {
            assertNotLastActiveOwner(orgId, m);
        }
        mine.forEach(membershipRepository::delete);
        try {
            userRepository.deleteById(userId);
        } catch (org.springframework.dao.DataIntegrityViolationException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "user still has memberships in other organizations");
        }
        return org.springframework.http.ResponseEntity.noContent().build();
    }

    /** Recent system log entries for the org (admin audit view). */
    @GetMapping("/logs")
    public List<SystemLog> logs(@RequestHeader("X-Org-Id") String orgId) {
        orgContext.requireRole(orgId, "org_owner", "org_admin");
        return systemLogRepository.findTop50ByOrgIdOrderByCreatedAtDesc(orgId);
    }

    /**
     * Client-supplied audit entries are application events only. The action
     * must be a plain snake_case token — server-owned namespaces
     * (platform.*, membership.*, member.*, owner.*) can never be forged, and
     * the actor is always the authenticated principal: user_id comes from the
     * token and user_name from the verified Firebase email, never the body.
     */
    private static final java.util.regex.Pattern CLIENT_ACTION =
            java.util.regex.Pattern.compile("^[a-z0-9_]{1,64}$");
    private static final List<String> RESERVED_ACTION_PREFIXES = List.of(
            "platform_", "membership_", "member_", "owner_");
    private static final List<String> CLIENT_LEVELS = List.of("info", "warning", "error");
    private static final int MAX_MESSAGE_LENGTH = 1000;

    /** Append an audit entry — back-office members may log their own actions. */
    @PostMapping("/logs")
    public SystemLog addLog(@RequestHeader("X-Org-Id") String orgId,
                            @RequestBody Map<String, Object> body) {
        orgContext.requireOps(orgId);
        String action = str(body, "action");
        if (action == null || !CLIENT_ACTION.matcher(action).matches()
                || RESERVED_ACTION_PREFIXES.stream().anyMatch(action::startsWith)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "action must be a client audit token (e.g. org_delete)");
        }
        String level = strOr(body, "level", "info");
        if (!CLIENT_LEVELS.contains(level)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "invalid level");
        }
        String message = str(body, "message");
        if (message == null || message.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "message is required");
        }
        if (message.length() > MAX_MESSAGE_LENGTH) {
            message = message.substring(0, MAX_MESSAGE_LENGTH);
        }
        AppUserPrincipal p = orgContext.principal();
        SystemLog l = new SystemLog();
        l.setId(UUID.randomUUID().toString());
        l.setLevel(level);
        l.setMessage(message);
        // Verified token email is the display identity; a client-supplied
        // user_name could impersonate another actor, so it is never trusted.
        l.setUserName(p.email() != null && !p.email().isBlank() ? p.email() : p.uid());
        l.setUserId(p.uid());
        l.setAction(action);
        l.setOrgId(orgId);
        l.setCreatedAt(Instant.now());
        return systemLogRepository.save(l);
    }

    private static String str(Map<String, Object> b, String k) {
        Object v = b.get(k);
        return v != null ? v.toString() : null;
    }

    private static String strOr(Map<String, Object> b, String k, String def) {
        String v = str(b, k);
        return v != null && !v.isBlank() ? v : def;
    }
}
