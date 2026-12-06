package com.gympro.api.members;

import com.gympro.api.auth.OrgContextService;
import com.gympro.api.mail.EmailService;
import com.gympro.api.model.Member;
import com.gympro.api.model.MemberInvitation;
import com.gympro.api.model.MemberSubscription;
import com.gympro.api.model.MembershipPlan;
import com.gympro.api.model.OrganizationMembership;
import com.gympro.api.platform.PlatformAdminController;
import com.gympro.api.repository.MemberInvitationRepository;
import com.gympro.api.repository.MemberRepository;
import com.gympro.api.repository.MemberSubscriptionRepository;
import com.gympro.api.repository.MembershipPlanRepository;
import com.gympro.api.repository.TrainerRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/members")
public class MemberController {

    private static final java.security.SecureRandom RANDOM = new java.security.SecureRandom();
    private static final int INVITE_TTL_DAYS = 7;

    private final MemberRepository memberRepository;
    private final MemberInvitationRepository inviteRepository;
    private final OrgContextService orgContext;
    private final EmailService emailService;
    private final MemberSubscriptionRepository subscriptionRepository;
    private final MembershipPlanRepository planRepository;
    private final TrainerRepository trainerRepository;
    private final MemberLifecycleService lifecycle;

    public MemberController(MemberRepository memberRepository,
                            MemberInvitationRepository inviteRepository,
                            OrgContextService orgContext,
                            EmailService emailService,
                            MemberSubscriptionRepository subscriptionRepository,
                            MembershipPlanRepository planRepository,
                            TrainerRepository trainerRepository,
                            MemberLifecycleService lifecycle) {
        this.memberRepository = memberRepository;
        this.inviteRepository = inviteRepository;
        this.orgContext = orgContext;
        this.emailService = emailService;
        this.subscriptionRepository = subscriptionRepository;
        this.planRepository = planRepository;
        this.trainerRepository = trainerRepository;
        this.lifecycle = lifecycle;
    }

    /**
     * Maps a legacy {@code members.status} label onto the authoritative
     * {@code account_status} vocabulary. Returns null for unrecognized labels —
     * the account state is left untouched rather than guessed.
     */
    private static String mapAccountStatus(String legacyStatus) {
        if (legacyStatus == null) return null;
        return switch (legacyStatus.trim().toUpperCase(java.util.Locale.ROOT)) {
            case "ACTIVE", "SUSPENDED", "PENDING", "INACTIVE" -> legacyStatus.trim().toUpperCase(java.util.Locale.ROOT);
            default -> null;
        };
    }

    /**
     * Legacy status edits must never diverge from account_status. Suspension
     * and reactivation go through the lifecycle service so the same guards
     * apply as the Reconciliation workflow (reactivation requires a valid
     * membership; suspension records reason/actor).
     */
    private void applyAccountStatus(Member member, String legacyStatus) {
        String acct = mapAccountStatus(legacyStatus);
        if (acct == null) return;
        if ("SUSPENDED".equals(acct) && !"SUSPENDED".equals(member.getAccountStatus())) {
            lifecycle.suspend(member, "Suspended via member profile", orgContext.principal().uid());
        } else if ("ACTIVE".equals(acct) && "SUSPENDED".equals(member.getAccountStatus())) {
            lifecycle.reactivate(member);
        } else {
            member.setAccountStatus(acct);
        }
    }

    /** Referenced trainer/plan must belong to this org — members.trainer_id
     *  and members.plan_id are global FKs, so an unchecked id creates a
     *  cross-tenant reference. */
    private void requireOrgTrainer(String orgId, String trainerId) {
        if (trainerId == null || trainerId.isBlank()) return;
        trainerRepository.findById(trainerId)
                .filter(t -> orgId.equals(t.getOrganizationId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "trainer_id does not belong to this organization"));
    }

    private com.gympro.api.model.MembershipPlan requireOrgPlan(String orgId, String planId) {
        if (planId == null || planId.isBlank()) return null;
        return planRepository.findById(planId)
                .filter(p -> orgId.equals(p.getOrganizationId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "plan_id does not belong to this organization"));
    }

    /**
     * Multi-member plans (couple/family, member_capacity &gt; 1) cannot be
     * enrolled as ordinary single-member plans — linked-member enrollment is
     * not implemented yet, so assignment is rejected until it is.
     */
    private void requireSingleMemberPlan(com.gympro.api.model.MembershipPlan plan) {
        if (plan != null && plan.getMemberCapacity() != null && plan.getMemberCapacity() > 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "plan \"" + plan.getName() + "\" covers " + plan.getMemberCapacity()
                            + " members — linked-member enrollment is not yet supported");
        }
    }

    @GetMapping
    public List<Member> list(@RequestHeader("X-Org-Id") String orgId,
                             @RequestParam(required = false) Integer page,
                             @RequestParam(required = false) Integer size) {
        OrganizationMembership m = orgContext.requireOps(orgId);
        String branch = orgContext.readBranchScope(m);
        if (page != null) {
            Page<Member> p = branch != null
                    ? memberRepository.findByOrganizationIdAndBranchId(orgId, branch,
                            PageRequest.of(page, size != null ? size : 20, Sort.by("createdAt").descending()))
                    : memberRepository.findByOrganizationId(orgId,
                            PageRequest.of(page, size != null ? size : 20, Sort.by("createdAt").descending()));
            return p.getContent();
        }
        return branch != null
                ? memberRepository.findByOrganizationIdAndBranchIdOrderByCreatedAtDesc(orgId, branch)
                : memberRepository.findByOrganizationIdOrderByCreatedAtDesc(orgId);
    }

    /**
     * Lightweight member lookup for pickers (invoice billing, etc.). Matches
     * name/phone/email case-insensitively within the caller's org+branch
     * scope and returns only display fields — never internal-only data.
     */
    @GetMapping("/lookup")
    public List<Map<String, Object>> lookup(@RequestHeader("X-Org-Id") String orgId,
                                            @RequestParam(required = false) String q) {
        OrganizationMembership m = orgContext.requireOps(orgId);
        String branch = orgContext.readBranchScope(m);
        String needle = q == null ? "" : q.trim().toLowerCase();
        List<Member> all = branch != null
                ? memberRepository.findByOrganizationIdAndBranchIdOrderByCreatedAtDesc(orgId, branch)
                : memberRepository.findByOrganizationIdOrderByCreatedAtDesc(orgId);
        return all.stream()
                .filter(x -> needle.isEmpty()
                        || (x.getName() != null && x.getName().toLowerCase().contains(needle))
                        || (x.getPhone() != null && x.getPhone().contains(needle))
                        || (x.getEmail() != null && x.getEmail().toLowerCase().contains(needle)))
                .limit(20)
                .map(x -> Map.<String, Object>of(
                        "id", x.getId(),
                        "name", x.getName() != null ? x.getName() : "",
                        "phone", x.getPhone() != null ? x.getPhone() : "",
                        "email", x.getEmail() != null ? x.getEmail() : "",
                        "plan_name", x.getPlanName() != null ? x.getPlanName() : "",
                        "account_status", x.getAccountStatus() != null ? x.getAccountStatus() : "ACTIVE"))
                .toList();
    }

    @GetMapping("/active")
    public List<Member> active(@RequestHeader("X-Org-Id") String orgId) {
        OrganizationMembership m = orgContext.requireOps(orgId);
        String branch = orgContext.readBranchScope(m);
        return branch != null
                ? memberRepository.findByOrganizationIdAndBranchIdAndAccountStatus(orgId, branch, "ACTIVE")
                : memberRepository.findByOrganizationIdAndAccountStatus(orgId, "ACTIVE");
    }

    @GetMapping("/expiring")
    public List<Member> expiring(@RequestHeader("X-Org-Id") String orgId) {
        OrganizationMembership m = orgContext.requireOps(orgId);
        String branch = orgContext.readBranchScope(m);
        return branch != null
                ? memberRepository.findByOrganizationIdAndBranchIdAndExpiryDateBefore(orgId, branch, LocalDate.now())
                : memberRepository.findByOrganizationIdAndExpiryDateBefore(orgId, LocalDate.now());
    }

    @GetMapping("/{id}")
    public Member get(@RequestHeader("X-Org-Id") String orgId, @PathVariable String id) {
        OrganizationMembership m = orgContext.requireOps(orgId);
        return memberRepository.findById(id)
                .filter(x -> x.getOrganizationId().equals(orgId))
                .filter(x -> orgContext.canSeeBranch(m, x.getBranchId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    @PostMapping
    public Member create(@RequestHeader("X-Org-Id") String orgId,
                         @RequestBody Map<String, Object> body) {
        OrganizationMembership m = orgContext.requireRole(orgId,
                "org_owner", "org_admin", "branch_manager", "staff");
        Member member = new Member();
        member.setId(UUID.randomUUID().toString());
        member.setOrganizationId(orgId);
        member.setBranchId(orgContext.resolveBranchId(orgId, m, body.get("branch_id")));
        member.setName(str(body, "name"));
        member.setEmail(str(body, "email"));
        member.setPhone(str(body, "phone"));
        member.setMembershipType(str(body, "membership_type"));
        member.setStatus(strOr(body, "status", "Active"));
        String acct = mapAccountStatus(member.getStatus());
        if (acct != null) member.setAccountStatus(acct);
        requireOrgTrainer(orgId, str(body, "trainer_id"));
        requireSingleMemberPlan(requireOrgPlan(orgId, str(body, "plan_id")));
        member.setTrainerId(str(body, "trainer_id"));
        member.setPlanId(str(body, "plan_id"));
        member.setPlanName(str(body, "plan_name"));
        member.setJoinDate(date(body, "join_date"));
        member.setStartDate(date(body, "start_date"));
        member.setExpiryDate(date(body, "expiry_date"));
        member.setCreatedAt(Instant.now());
        if (member.getName() == null || member.getName().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "name is required");
        }
        Member saved = memberRepository.save(member);
        recordSubscription(orgId, m, saved, null);
        if (body.get("send_invite") != null && Boolean.parseBoolean(String.valueOf(body.get("send_invite")))
                && saved.getEmail() != null && !saved.getEmail().isBlank() && saved.getUserId() == null) {
            sendInvite(orgId, m, saved);
        }
        return saved;
    }

    /** Creates a one-time invite token (hash-only stored) and emails it. */
    private void sendInvite(String orgId, OrganizationMembership inviter, Member member) {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String raw = "gympro_mem_" + java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        MemberInvitation inv = new MemberInvitation();
        inv.setId(UUID.randomUUID().toString());
        inv.setTokenHash(PlatformAdminController.sha256(raw));
        inv.setOrganizationId(orgId);
        inv.setBranchId(member.getBranchId());
        inv.setMemberId(member.getId());
        inv.setInvitedBy(orgContext.principal().uid());
        inv.setExpiresAt(Instant.now().plus(INVITE_TTL_DAYS, java.time.temporal.ChronoUnit.DAYS));
        inviteRepository.save(inv);
        emailService.sendMemberInvite(member.getEmail(), member.getName(), raw, inv.getId());
    }

    @PutMapping("/{id}")
    public Member update(@RequestHeader("X-Org-Id") String orgId,
                         @PathVariable String id,
                         @RequestBody Map<String, Object> body) {
        OrganizationMembership m = orgContext.requireRole(orgId, "org_owner", "org_admin", "branch_manager", "staff");
        Member member = memberRepository.findById(id)
                .filter(x -> x.getOrganizationId().equals(orgId))
                .filter(x -> orgContext.canSeeBranch(m, x.getBranchId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (body.containsKey("name")) member.setName(str(body, "name"));
        if (body.containsKey("email")) member.setEmail(str(body, "email"));
        if (body.containsKey("phone")) member.setPhone(str(body, "phone"));
        if (body.containsKey("status")) {
            member.setStatus(str(body, "status"));
            applyAccountStatus(member, member.getStatus());
        }
        if (body.containsKey("membership_type")) member.setMembershipType(str(body, "membership_type"));
        if (body.containsKey("trainer_id")) {
            requireOrgTrainer(orgId, str(body, "trainer_id"));
            member.setTrainerId(str(body, "trainer_id"));
        }
        if (body.containsKey("plan_id")) {
            requireSingleMemberPlan(requireOrgPlan(orgId, str(body, "plan_id")));
            member.setPlanId(str(body, "plan_id"));
        }
        if (body.containsKey("plan_name")) member.setPlanName(str(body, "plan_name"));
        if (body.containsKey("expiry_date")) member.setExpiryDate(date(body, "expiry_date"));
        Member saved = memberRepository.save(member);
        if (body.containsKey("plan_id")) {
            // Plan change = new subscription period; close the previous one.
            subscriptionRepository
                    .findFirstByMemberIdAndStatusOrderByCreatedAtDesc(member.getId(), "active")
                    .ifPresent(prev -> {
                        prev.setStatus("cancelled");
                        subscriptionRepository.save(prev);
                    });
            recordSubscription(orgId, m, saved, null);
        }
        return saved;
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@RequestHeader("X-Org-Id") String orgId,
                                       @PathVariable String id) {
        OrganizationMembership m = orgContext.requireRole(orgId, "org_owner", "org_admin");
        Member member = memberRepository.findById(id)
                .filter(x -> x.getOrganizationId().equals(orgId))
                .filter(x -> orgContext.canSeeBranch(m, x.getBranchId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        try {
            memberRepository.delete(member);
        } catch (org.springframework.dao.DataIntegrityViolationException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "member has related records (attendance, payments, bookings) and cannot be deleted");
        }
        return ResponseEntity.noContent().build();
    }

    /** Org-scoped subscription history — back-office roles only. */
    @GetMapping("/subscriptions")
    public List<MemberSubscription> subscriptions(@RequestHeader("X-Org-Id") String orgId,
                                                  @RequestParam(required = false) String member_id) {
        OrganizationMembership m = orgContext.requireRole(orgId,
                "org_owner", "org_admin", "branch_manager", "staff");
        String branch = orgContext.readBranchScope(m);
        List<MemberSubscription> rows = member_id != null
                ? subscriptionRepository.findByOrganizationIdAndMemberIdOrderByCreatedAtDesc(orgId, member_id)
                : subscriptionRepository.findByOrganizationIdOrderByCreatedAtDesc(orgId);
        return branch != null ? rows.stream()
                .filter(s -> branch.equals(s.getBranchId())).toList() : rows;
    }

    /**
     * Appends a subscription-history row capturing plan + price at purchase
     * time. Member.plan* fields remain the live pointer; this row is the
     * immutable historical record (Phase 6).
     */
    private void recordSubscription(String orgId, OrganizationMembership actor, Member member, String paymentId) {
        if (member.getPlanId() == null || member.getPlanId().isBlank()) return;
        MemberSubscription s = new MemberSubscription();
        s.setId(UUID.randomUUID().toString());
        s.setOrganizationId(orgId);
        s.setBranchId(member.getBranchId());
        s.setMemberId(member.getId());
        s.setPlanId(member.getPlanId());
        s.setPlanName(member.getPlanName());
        s.setStartDate(member.getStartDate());
        s.setEndDate(member.getExpiryDate());
        s.setPaymentId(paymentId);
        s.setCreatedBy(actor.getUserId());
        s.setCreatedAt(Instant.now());
        Instant now = Instant.now();
        planRepository.findById(member.getPlanId())
                .filter(pl -> pl.getOrganizationId().equals(orgId))
                .ifPresent(pl -> {
                    // Snapshot the offer-aware payable price at enrollment —
                    // later plan edits never rewrite this historical record.
                    s.setPrice(com.gympro.api.plans.PlanPricing.payablePrice(pl, now));
                    s.setOriginalPrice(pl.getPrice());
                    s.setDiscountAmount(com.gympro.api.plans.PlanPricing.savings(pl, now));
                    if (com.gympro.api.plans.PlanPricing.offerActive(pl, now)) {
                        s.setOfferTitle(pl.getOfferTitle());
                    }
                    if (pl.getCurrency() != null) s.setCurrency(pl.getCurrency());
                });
        s.setStatus(member.getExpiryDate() != null && member.getExpiryDate().isBefore(LocalDate.now())
                ? "expired" : "active");
        // Dedupe: identical active subscription (same plan + end date) must
        // not be recorded twice — e.g. a retried member update.
        if ("active".equals(s.getStatus())) {
            boolean duplicate = subscriptionRepository
                    .findByOrganizationIdAndMemberIdOrderByCreatedAtDesc(orgId, member.getId())
                    .stream()
                    .anyMatch(x -> "active".equals(x.getStatus())
                            && member.getPlanId().equals(x.getPlanId())
                            && java.util.Objects.equals(member.getExpiryDate(), x.getEndDate()));
            if (duplicate) return;
        }
        subscriptionRepository.save(s);
    }

    private static String str(Map<String, Object> b, String k) {
        Object v = b.get(k);
        return v != null ? v.toString() : null;
    }

    private static String strOr(Map<String, Object> b, String k, String def) {
        String v = str(b, k);
        return v != null ? v : def;
    }

    private static LocalDate date(Map<String, Object> b, String k) {
        String v = str(b, k);
        if (v == null || v.isBlank()) return null;
        try {
            return LocalDate.parse(v);
        } catch (java.time.format.DateTimeParseException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "invalid date: " + k);
        }
    }
}
