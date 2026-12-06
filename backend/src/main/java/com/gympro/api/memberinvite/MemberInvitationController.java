package com.gympro.api.memberinvite;

import com.gympro.api.auth.OrgContextService;
import com.gympro.api.mail.EmailService;
import com.gympro.api.model.*;
import com.gympro.api.platform.PlatformAdminController;
import com.gympro.api.repository.*;
import com.gympro.api.security.AppUserPrincipal;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;

/** Owner-issued member invitations + secure member identity linking. */
@RestController
@RequestMapping("/api")
public class MemberInvitationController {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int INVITE_TTL_DAYS = 7;

    private final MemberInvitationRepository inviteRepo;
    private final MemberRepository memberRepo;
    private final OrganizationMembershipRepository membershipRepo;
    private final SystemLogRepository logRepo;
    private final TrainerRepository trainerRepo;
    private final OrgContextService orgContext;
    private final EmailService emailService;
    private final InviteTokenCipher tokenCipher;
    private final UserRepository userRepo;
    private final OrganizationRepository orgRepo;

    /** Roles that may be granted through an org invitation — never elevated. */
    private static final List<String> INVITABLE_ROLES = List.of("member", "staff", "trainer", "branch_manager");

    public MemberInvitationController(MemberInvitationRepository inviteRepo,
                                      MemberRepository memberRepo,
                                      OrganizationMembershipRepository membershipRepo,
                                      SystemLogRepository logRepo,
                                      TrainerRepository trainerRepo,
                                      OrgContextService orgContext,
                                      EmailService emailService,
                                      InviteTokenCipher tokenCipher,
                                      UserRepository userRepo,
                                      OrganizationRepository orgRepo) {
        this.inviteRepo = inviteRepo;
        this.memberRepo = memberRepo;
        this.membershipRepo = membershipRepo;
        this.logRepo = logRepo;
        this.trainerRepo = trainerRepo;
        this.orgContext = orgContext;
        this.emailService = emailService;
        this.tokenCipher = tokenCipher;
        this.userRepo = userRepo;
        this.orgRepo = orgRepo;
    }

    private void audit(String orgId, String action, String detail) {
        SystemLog log = new SystemLog();
        log.setId(UUID.randomUUID().toString());
        log.setOrgId(orgId);
        log.setLevel("info");
        log.setAction(action);
        log.setMessage(detail);
        log.setUserId(orgContext.principal().uid());
        log.setCreatedAt(Instant.now());
        logRepo.save(log);
    }

    /**
     * Staff-facing: list invitations for an org (metadata only, never tokens).
     * Default returns every attempt (full audit trail). With {@code group=current}
     * the response collapses to the single current invitation per member — or per
     * invite email+role for account invites — and embeds the member's earlier
     * attempts in a {@code history} array so nothing is lost.
     */
    @GetMapping("/member-invitations")
    public List<Map<String, Object>> list(@RequestHeader("X-Org-Id") String orgId,
                                          @RequestParam(required = false) String group,
                                          @RequestParam(required = false) String role) {
        orgContext.requireRole(orgId, "org_owner", "org_admin", "branch_manager", "staff");
        Instant now = Instant.now();
        List<MemberInvitation> rows = inviteRepo.findByOrganizationIdOrderByCreatedAtDesc(orgId);
        Set<String> roles = parseRoleFilter(role);
        if (roles != null) {
            rows = rows.stream()
                    .filter(i -> roles.contains(i.getInviteRole() != null ? i.getInviteRole() : "member"))
                    .toList();
        }
        if (!"current".equalsIgnoreCase(group)) {
            return rows.stream().map(i -> inviteRow(i, now)).toList();
        }
        return currentInvitations(rows, now);
    }

    /** Unfiltered list — every invitation attempt in the org (audit view). */
    public List<Map<String, Object>> list(String orgId, String group) {
        return list(orgId, group, null);
    }

    /**
     * Optional recipient-type filter: a single role or comma-separated list
     * (e.g. {@code role=member} or {@code role=staff,branch_manager}). Unknown
     * roles are rejected so a typo can never silently return an empty list.
     * Filtering happens server-side before grouping, so member and trainer
     * invitation queries can never leak into each other.
     */
    private static Set<String> parseRoleFilter(String role) {
        if (role == null || role.isBlank()) return null;
        Set<String> roles = new LinkedHashSet<>();
        for (String part : role.split(",")) {
            String r = part.trim().toLowerCase(Locale.ROOT);
            if (r.isEmpty()) continue;
            if (!INVITABLE_ROLES.contains(r)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "role must be one of " + INVITABLE_ROLES);
            }
            roles.add(r);
        }
        return roles.isEmpty() ? null : roles;
    }

    /** Metadata-only row shared by flat and grouped list responses. */
    private Map<String, Object> inviteRow(MemberInvitation i, Instant now) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", i.getId());
        row.put("member_id", i.getMemberId() != null ? i.getMemberId() : "");
        row.put("trainer_id", i.getTrainerId() != null ? i.getTrainerId() : "");
        row.put("invite_role", i.getInviteRole() != null ? i.getInviteRole() : "member");
        row.put("invite_email", i.getInviteEmail() != null ? i.getInviteEmail() : "");
        row.put("branch_id", i.getBranchId() != null ? i.getBranchId() : "");
        row.put("expires_at", i.getExpiresAt().toString());
        row.put("redeemed_at", i.getRedeemedAt() != null ? i.getRedeemedAt().toString() : "");
        row.put("revoked_at", i.getRevokedAt() != null ? i.getRevokedAt().toString() : "");
        row.put("created_at", i.getCreatedAt().toString());
        row.put("link_available", i.getInviteTokenEnc() != null);
        row.put("status", inviteStatus(i, now));
        return row;
    }

    /**
     * Grouping identity: org is already scoped by the query; member invites group
     * by member_id, account invites by normalized email+role. Rows with neither
     * identifier can never be merged, so each forms its own group.
     */
    private static String inviteGroupKey(MemberInvitation i) {
        if (i.getTrainerId() != null && !i.getTrainerId().isBlank()) return "t:" + i.getTrainerId();
        if (i.getMemberId() != null && !i.getMemberId().isBlank()) return "m:" + i.getMemberId();
        if (i.getInviteEmail() != null && !i.getInviteEmail().isBlank()) {
            return "a:" + i.getInviteEmail().trim().toLowerCase(Locale.ROOT)
                    + "|" + (i.getInviteRole() != null ? i.getInviteRole() : "member");
        }
        return "u:" + i.getId();
    }

    /**
     * One row per group: the most recently created invitation is current — the
     * lifecycle guarantee that a resend/redeem/revoke mutates the same row means
     * the newest attempt always represents the member's live state. Ordering is
     * deterministic (created_at desc, id desc) so ties cannot flip rows. Older
     * attempts stay reachable via each row's {@code history} array.
     */
    private List<Map<String, Object>> currentInvitations(List<MemberInvitation> rows, Instant now) {
        Map<String, List<MemberInvitation>> groups = new LinkedHashMap<>();
        for (MemberInvitation i : rows) {
            groups.computeIfAbsent(inviteGroupKey(i), k -> new ArrayList<>()).add(i);
        }
        List<Map<String, Object>> out = new ArrayList<>();
        for (List<MemberInvitation> group : groups.values()) {
            group.sort(Comparator
                    .comparing(MemberInvitation::getCreatedAt, Comparator.reverseOrder())
                    .thenComparing(MemberInvitation::getId, Comparator.reverseOrder()));
            Map<String, Object> row = inviteRow(group.get(0), now);
            row.put("history", group.subList(1, group.size()).stream()
                    .map(i -> inviteRow(i, now)).toList());
            out.add(row);
        }
        return out;
    }

    /** Canonical lifecycle status shared by list + preview. */
    private static String inviteStatus(MemberInvitation i, Instant now) {
        if (i.getRedeemedAt() != null) return "redeemed";
        if (i.getRevokedAt() != null) return "revoked";
        if (!i.getExpiresAt().isAfter(now)) return "expired";
        return "pending";
    }

    /**
     * Staff-facing: issue an invitation. Two shapes:
     *  - member invite: body.member_id → links a Member record (role=member)
     *  - account invite: body.role ∈ {staff, trainer, branch_manager} + optional
     *    branch_id/email → creates an org membership on redeem (no Member record)
     * Returns the raw token once plus a copyable invite link and a truthful
     * email_sent flag.
     */
    @PostMapping("/member-invitations")
    @Transactional
    public Map<String, Object> invite(@RequestHeader("X-Org-Id") String orgId,
                                      @RequestBody Map<String, Object> body) {
        OrganizationMembership caller = orgContext.requireRole(orgId,
                "org_owner", "org_admin", "branch_manager", "staff");
        String memberId = body.get("member_id") != null ? String.valueOf(body.get("member_id")) : null;
        String trainerId = body.get("trainer_id") != null ? String.valueOf(body.get("trainer_id")) : null;
        String role = body.get("role") != null ? String.valueOf(body.get("role")) : "member";
        if (trainerId != null && !trainerId.isBlank() && !"trainer".equals(role)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "trainer_id requires role=trainer");
        }
        if (!INVITABLE_ROLES.contains(role)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "role must be one of " + INVITABLE_ROLES);
        }
        // Account invites (staff/trainer/manager) are not open to plain staff.
        if (!"member".equals(role) && "staff".equals(caller.getRole())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Only owner, admin or branch manager can invite staff accounts");
        }

        Member m = null;
        Trainer trainer = null;
        String branchId;
        String inviteEmail = body.get("email") != null && !String.valueOf(body.get("email")).isBlank()
                ? String.valueOf(body.get("email")).trim() : null;
        if (trainerId != null && !trainerId.isBlank()) {
            // Trainer invite: binds the account invite to a specific trainer
            // record in this org (and branch, when the caller is branch-scoped).
            trainer = trainerRepo.findById(trainerId.trim())
                    .filter(t -> t.getOrganizationId().equals(orgId))
                    .filter(t -> orgContext.canSeeBranch(caller, t.getBranchId()))
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "trainer not found"));
            branchId = trainer.getBranchId();
            if (inviteEmail == null && trainer.getEmail() != null) inviteEmail = trainer.getEmail();
        } else if ("member".equals(role)) {
            if (memberId == null || memberId.isBlank()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "member_id required for member invites");
            }
            // Pessimistic lock on the member row serializes concurrent invite
            // requests for the same member, closing the check-then-insert race.
            m = memberRepo.findByIdForUpdate(memberId)
                    .filter(x -> x.getOrganizationId().equals(orgId))
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "member not found"));
            if (m.getUserId() != null) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "member already linked to a user");
            }
            branchId = m.getBranchId();
            if (inviteEmail == null && m.getEmail() != null) inviteEmail = m.getEmail();
        } else {
            branchId = orgContext.resolveBranchId(orgId, caller, body.get("branch_id"));
        }

        // Dedupe: a still-valid pending invitation for the same member (or the
        // same account-invite email+role) is reused — copying/sharing must
        // never mint a second active token. Resend remains the explicit
        // rotation path.
        Instant now = Instant.now();
        Optional<MemberInvitation> pending;
        if (trainer != null) {
            pending = inviteRepo.findFirstByOrganizationIdAndTrainerIdAndRedeemedAtIsNullAndRevokedAtIsNullAndExpiresAtAfterOrderByCreatedAtDesc(
                    orgId, trainer.getId(), now);
        } else {
            pending = "member".equals(role)
                    ? inviteRepo.findFirstByOrganizationIdAndMemberIdAndRedeemedAtIsNullAndRevokedAtIsNullAndExpiresAtAfterOrderByCreatedAtDesc(
                            orgId, m.getId(), now)
                    : (inviteEmail != null && !inviteEmail.isBlank()
                            ? inviteRepo.findFirstByOrganizationIdAndInviteEmailAndInviteRoleAndRedeemedAtIsNullAndRevokedAtIsNullAndExpiresAtAfterOrderByCreatedAtDesc(
                                    orgId, inviteEmail, role, now)
                            : Optional.empty());
        }
        if (pending.isPresent()) {
            return reusedInviteResponse(pending.get());
        }

        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String raw = "gympro_mem_" + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);

        MemberInvitation inv = new MemberInvitation();
        inv.setId(UUID.randomUUID().toString());
        inv.setTokenHash(PlatformAdminController.sha256(raw));
        inv.setOrganizationId(orgId);
        inv.setBranchId(branchId);
        inv.setMemberId(m != null ? m.getId() : null);
        inv.setTrainerId(trainer != null ? trainer.getId() : null);
        inv.setInviteRole(role);
        inv.setInviteEmail(inviteEmail);
        inv.setInvitedBy(orgContext.principal().uid());
        inv.setExpiresAt(now.plus(INVITE_TTL_DAYS, ChronoUnit.DAYS));
        inv.setInviteTokenEnc(tokenCipher.encrypt(raw));
        inviteRepo.save(inv);
        audit(orgId, "member.invite_created",
                "invite=" + inv.getId() + " role=" + role + (m != null ? " member=" + m.getId() : ""));

        boolean emailSent = inviteEmail != null && !inviteEmail.isBlank() && sendInviteEmail(inv, raw, m);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", inv.getId());
        out.put("token", raw);               // raw token returned once — only hash stored
        out.put("invite_link", emailService.inviteLink(raw));
        out.put("expires_at", inv.getExpiresAt().toString());
        out.put("email_sent", emailSent);
        out.put("reused", false);
        return out;
    }

    /**
     * Response for a deduplicated create: returns the existing pending invite
     * with its recoverable token so the caller gets a working link without a
     * new row. Legacy rows (pre-V15, no stored token) cannot be replayed —
     * the caller must resend to rotate.
     */
    private Map<String, Object> reusedInviteResponse(MemberInvitation inv) {
        String raw = tokenCipher.decrypt(inv.getInviteTokenEnc());
        if (raw == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "A pending invitation already exists for this member; use resend to generate a new link");
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", inv.getId());
        out.put("token", raw);
        out.put("invite_link", emailService.inviteLink(raw));
        out.put("expires_at", inv.getExpiresAt().toString());
        out.put("email_sent", false);
        out.put("reused", true);
        return out;
    }

    /**
     * Staff-facing: recover the raw token for an existing pending invitation
     * so the client can rebuild the shareable link on its own domain.
     * Creates nothing; legacy rows without stored token return 409.
     */
    @GetMapping("/member-invitations/{id}/link")
    public Map<String, Object> link(@RequestHeader("X-Org-Id") String orgId,
                                    @PathVariable String id) {
        orgContext.requireRole(orgId, "org_owner", "org_admin", "branch_manager", "staff");
        MemberInvitation inv = inviteRepo.findById(id)
                .filter(i -> i.getOrganizationId().equals(orgId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (inv.getRedeemedAt() != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "invitation already redeemed");
        }
        if (inv.getRevokedAt() != null) {
            throw new ResponseStatusException(HttpStatus.GONE, "invitation revoked");
        }
        if (!inv.getExpiresAt().isAfter(Instant.now())) {
            throw new ResponseStatusException(HttpStatus.GONE, "invitation expired");
        }
        String raw = tokenCipher.decrypt(inv.getInviteTokenEnc());
        if (raw == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "link unavailable for this invitation; use resend to generate a new one");
        }
        return Map.of("id", inv.getId(), "token", raw,
                "expires_at", inv.getExpiresAt().toString());
    }

    /**
     * Bind the redeemed trainer invitation to its trainer profile so the
     * account resolves to a real trainer identity (portal, clients, plans).
     * Resolution order: explicit trainer_id on the invite, then an unlinked
     * trainer row in the same org whose email matches the invite email.
     * A profile already owned by a different account is a hard conflict —
     * redemption must never silently reassign someone else's trainer record.
     * Missing/unmatched profiles do not fail redemption: the org membership
     * role still stands and staff can link the profile manually.
     */
    private void linkTrainerProfile(MemberInvitation inv, String uid) {
        if (!"trainer".equals(inv.getInviteRole())) return;
        Trainer t = null;
        if (inv.getTrainerId() != null && !inv.getTrainerId().isBlank()) {
            t = trainerRepo.findById(inv.getTrainerId().trim())
                    .filter(x -> x.getOrganizationId().equals(inv.getOrganizationId()))
                    .orElse(null);
        }
        if (t == null && inv.getInviteEmail() != null && !inv.getInviteEmail().isBlank()) {
            String email = inv.getInviteEmail().trim();
            t = trainerRepo.findByOrganizationId(inv.getOrganizationId()).stream()
                    .filter(x -> x.getUserId() == null)
                    .filter(x -> x.getEmail() != null
                            && x.getEmail().trim().equalsIgnoreCase(email))
                    .findFirst().orElse(null);
        }
        if (t == null) {
            audit(inv.getOrganizationId(), "member.invite_redeemed",
                    "uid=" + uid + " role=trainer trainer_profile=unmatched");
            return;
        }
        if (t.getUserId() != null && !t.getUserId().equals(uid)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "This trainer profile is already linked to another account");
        }
        if (t.getUserId() == null) {
            t.setUserId(uid);
            trainerRepo.save(t);
            audit(inv.getOrganizationId(), "trainer.profile_linked",
                    "trainer=" + t.getId() + " uid=" + uid);
        }
    }

    private boolean sendInviteEmail(MemberInvitation inv, String raw, Member m) {
        if ("member".equals(inv.getInviteRole()) && m != null) {
            return emailService.sendMemberInvite(inv.getInviteEmail(), m.getName(), raw, inv.getId());
        }
        return emailService.sendOrgInvite(inv.getInviteEmail(), inv.getInviteRole(), raw, inv.getId());
    }

    /** Resend: rotate the token (old link dies), extend expiry, optionally email. */
    @PostMapping("/member-invitations/{id}/resend")
    public Map<String, Object> resend(@RequestHeader("X-Org-Id") String orgId,
                                      @PathVariable String id,
                                      @RequestBody(required = false) Map<String, Object> body) {
        orgContext.requireRole(orgId, "org_owner", "org_admin", "branch_manager");
        MemberInvitation inv = inviteRepo.findById(id)
                .filter(i -> i.getOrganizationId().equals(orgId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (inv.getRedeemedAt() != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "invitation already redeemed");
        }
        if (inv.getRevokedAt() != null) {
            throw new ResponseStatusException(HttpStatus.GONE, "invitation revoked");
        }
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String raw = "gympro_mem_" + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        inv.setTokenHash(PlatformAdminController.sha256(raw));
        inv.setInviteTokenEnc(tokenCipher.encrypt(raw));
        inv.setExpiresAt(Instant.now().plus(INVITE_TTL_DAYS, ChronoUnit.DAYS));
        inviteRepo.save(inv);
        audit(orgId, "member.invite_resent", "invite=" + id);

        Member m = inv.getMemberId() != null ? memberRepo.findById(inv.getMemberId()).orElse(null) : null;
        boolean emailSent = inv.getInviteEmail() != null && !inv.getInviteEmail().isBlank()
                && sendInviteEmail(inv, raw, m);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", inv.getId());
        out.put("token", raw);
        out.put("invite_link", emailService.inviteLink(raw));
        out.put("expires_at", inv.getExpiresAt().toString());
        out.put("email_sent", emailSent);
        return out;
    }

    @PostMapping("/member-invitations/{id}/revoke")
    public Map<String, Object> revoke(@RequestHeader("X-Org-Id") String orgId,
                                      @PathVariable String id) {
        orgContext.requireRole(orgId, "org_owner", "org_admin", "branch_manager");
        MemberInvitation inv = inviteRepo.findById(id)
                .filter(i -> i.getOrganizationId().equals(orgId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (inv.getRedeemedAt() != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "invitation already redeemed");
        }
        inv.setRevokedAt(Instant.now());
        inviteRepo.save(inv);
        audit(orgId, "member.invite_revoked", "invite=" + id);
        return Map.of("id", id, "revoked", true);
    }

    /**
     * Public-ish redeem: any authenticated user holding a valid token links
     * their Firebase UID to the member record and gets a `member` membership.
     * Role is hardcoded — users can never self-assign staff/owner roles.
     */
    @PostMapping("/member-invitations/redeem")
    @Transactional
    public Map<String, Object> redeem(@RequestBody Map<String, Object> body) {
        AppUserPrincipal p = orgContext.principal();
        String raw = String.valueOf(body.getOrDefault("token", ""));
        if (raw.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "token required");
        }
        MemberInvitation inv = inviteRepo.findByTokenHash(PlatformAdminController.sha256(raw.trim()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "invalid invitation"));
        Instant now = Instant.now();
        if (inv.getRevokedAt() != null) throw new ResponseStatusException(HttpStatus.GONE, "invitation revoked");
        if (inv.getRedeemedAt() != null) throw new ResponseStatusException(HttpStatus.CONFLICT, "invitation already redeemed");
        if (!inv.getExpiresAt().isAfter(now)) throw new ResponseStatusException(HttpStatus.GONE, "invitation expired");
        enforceInviteEmailBinding(p, inv);

        int n = inviteRepo.redeem(inv.getId(), p.uid(), now);
        if (n == 0) throw new ResponseStatusException(HttpStatus.CONFLICT, "invitation already redeemed");

        // Account invite (staff/trainer/branch_manager): membership only —
        // no Member record involved. Never grants elevated roles.
        if (!"member".equals(inv.getInviteRole())) {
            if (!INVITABLE_ROLES.contains(inv.getInviteRole()) || "member".equals(inv.getInviteRole())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "unsupported invitation role");
            }
            String mid = p.uid() + ":" + inv.getOrganizationId();
            OrganizationMembership om = membershipRepo.findById(mid).orElseGet(() -> {
                OrganizationMembership x = new OrganizationMembership();
                x.setId(mid);
                x.setOrganizationId(inv.getOrganizationId());
                x.setUserId(p.uid());
                x.setJoinedAt(now);
                return x;
            });
            // Never downgrade an existing non-member role — invite only fills gaps.
            if (om.getRole() == null || om.getRole().isBlank() || "member".equals(om.getRole())) {
                om.setRole(inv.getInviteRole());
            }
            om.setStatus("active");
            if (om.getBranchId() == null) om.setBranchId(inv.getBranchId());
            membershipRepo.save(om);
            linkTrainerProfile(inv, p.uid());
            audit(inv.getOrganizationId(), "member.invite_redeemed",
                    "uid=" + p.uid() + " role=" + om.getRole());
            return Map.of("organization_id", inv.getOrganizationId(),
                    "branch_id", inv.getBranchId() != null ? inv.getBranchId() : "",
                    "role", om.getRole());
        }

        if (inv.getMemberId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "member invitation missing member record");
        }
        Member m = memberRepo.findById(inv.getMemberId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "member record missing"));
        if (m.getUserId() != null && !m.getUserId().equals(p.uid())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "member already linked to another user");
        }
        m.setUserId(p.uid());
        memberRepo.save(m);

        // Ensure an org membership exists. Never downgrade an existing
        // higher-privilege membership — a member invite only fills the gap.
        String mid = p.uid() + ":" + inv.getOrganizationId();
        OrganizationMembership om = membershipRepo.findById(mid).orElseGet(() -> {
            OrganizationMembership x = new OrganizationMembership();
            x.setId(mid);
            x.setOrganizationId(inv.getOrganizationId());
            x.setUserId(p.uid());
            x.setJoinedAt(now);
            return x;
        });
        if ("member".equals(om.getRole()) || om.getRole() == null || om.getRole().isBlank()) {
            om.setRole("member");
        }
        om.setStatus("active");
        if (om.getBranchId() == null) {
            om.setBranchId(inv.getBranchId());
        }
        membershipRepo.save(om);

        audit(inv.getOrganizationId(), "member.invite_redeemed",
                "member=" + m.getId() + " uid=" + p.uid());
        return Map.of("member_id", m.getId(), "organization_id", inv.getOrganizationId(),
                "branch_id", inv.getBranchId() != null ? inv.getBranchId() : "", "role", "member");
    }

    /**
     * Identity binding: when an invitation carries an intended email, only an
     * authenticated account whose <em>verified</em> email matches (case-
     * insensitive) may redeem it. The email is read from the MySQL users row —
     * synced from the verified Firebase token — never from client input.
     * Invitations with a null invite_email keep the legacy bearer-token
     * fallback (temporary compatibility for pre-binding records).
     */
    private void enforceInviteEmailBinding(AppUserPrincipal p, MemberInvitation inv) {
        String intended = inv.getInviteEmail();
        if (intended == null || intended.isBlank()) return;
        var account = userRepo.findById(p.uid()).orElse(null);
        if (account == null || !account.isEmailVerified()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Please verify your email address before accepting this invitation.");
        }
        String actual = account.getEmail();
        if (actual == null || !actual.trim().equalsIgnoreCase(intended.trim())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "This invitation was issued for a different email address.");
        }
    }

    /**
     * Authenticated invitee preview: returns only display-safe fields so the
     * join page can show who/where the invitation is for before redeeming.
     * Never exposes tokens, hashes, internal ids, or org internals.
     */
    @PostMapping("/member-invitations/preview")
    public Map<String, Object> preview(@RequestBody Map<String, Object> body) {
        orgContext.principal(); // authenticated users only — no anonymous oracle
        String raw = body.get("token") != null ? String.valueOf(body.get("token")) : "";
        if (raw.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "token required");
        }
        MemberInvitation inv = inviteRepo.findByTokenHash(PlatformAdminController.sha256(raw.trim()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "invalid invitation"));
        String status = inviteStatus(inv, Instant.now());

        String orgName = orgRepo.findById(inv.getOrganizationId())
                .map(com.gympro.api.model.Organization::getName).orElse("");
        String memberName = inv.getMemberId() != null
                ? memberRepo.findById(inv.getMemberId()).map(Member::getName).orElse("") : "";
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("organization_name", orgName);
        out.put("member_name", memberName);
        out.put("invite_email", inv.getInviteEmail() != null ? inv.getInviteEmail() : "");
        out.put("invite_role", inv.getInviteRole());
        out.put("status", status);
        out.put("expires_at", inv.getExpiresAt().toString());
        return out;
    }

    /** Member self-service: the caller's own linked member record (any org). */
    @GetMapping("/me/member")
    public Map<String, Object> myMember() {
        AppUserPrincipal p = orgContext.principal();
        Member m = memberRepo.findByUserId(p.uid())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no linked member record"));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", m.getId());
        out.put("organization_id", m.getOrganizationId());
        out.put("branch_id", m.getBranchId() != null ? m.getBranchId() : "");
        out.put("name", m.getName() != null ? m.getName() : "");
        out.put("email", m.getEmail() != null ? m.getEmail() : "");
        out.put("phone", m.getPhone() != null ? m.getPhone() : "");
        out.put("membership_type", m.getMembershipType() != null ? m.getMembershipType() : "");
        out.put("status", m.getStatus() != null ? m.getStatus() : "");
        out.put("plan_name", m.getPlanName() != null ? m.getPlanName() : "");
        out.put("start_date", m.getStartDate() != null ? m.getStartDate().toString() : "");
        out.put("expiry_date", m.getExpiryDate() != null ? m.getExpiryDate().toString() : "");
        out.put("trainer_id", m.getTrainerId() != null ? m.getTrainerId() : "");
        if (m.getTrainerId() != null) {
            trainerRepo.findById(m.getTrainerId())
                    .filter(t -> t.getOrganizationId().equals(m.getOrganizationId()))
                    .ifPresent(t -> {
                        out.put("trainer_name", t.getName() != null ? t.getName() : "");
                        out.put("trainer_specialization", t.getSpecialization() != null ? t.getSpecialization() : "");
                    });
        }
        return out;
    }
}
