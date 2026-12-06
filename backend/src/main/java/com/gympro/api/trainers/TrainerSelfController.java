package com.gympro.api.trainers;

import com.gympro.api.auth.OrgContextService;
import com.gympro.api.model.*;
import com.gympro.api.repository.*;
import com.gympro.api.security.AppUserPrincipal;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.*;

/**
 * Trainer self-service: the caller's own trainer profile plus the
 * org-scoped data assigned to it — clients, workout/diet plans, PT
 * sessions and classes. Every query is pinned to the trainer row resolved
 * from (org, user_id), so a trainer can never read another trainer's or
 * another org's assignments. Requires an active back-office membership in
 * the requested org — plain members get 403.
 */
@RestController
@RequestMapping("/api/me/trainer")
public class TrainerSelfController {

    private final TrainerRepository trainerRepo;
    private final MemberRepository memberRepo;
    private final WorkoutPlanRepository workoutRepo;
    private final DietPlanRepository dietRepo;
    private final PtSessionRepository sessionRepo;
    private final GymClassRepository classRepo;
    private final BranchRepository branchRepo;
    private final OrganizationRepository orgRepo;
    private final SystemLogRepository logRepo;
    private final OrgContextService orgContext;

    public TrainerSelfController(TrainerRepository trainerRepo,
                                 MemberRepository memberRepo,
                                 WorkoutPlanRepository workoutRepo,
                                 DietPlanRepository dietRepo,
                                 PtSessionRepository sessionRepo,
                                 GymClassRepository classRepo,
                                 BranchRepository branchRepo,
                                 OrganizationRepository orgRepo,
                                 SystemLogRepository logRepo,
                                 OrgContextService orgContext) {
        this.trainerRepo = trainerRepo;
        this.memberRepo = memberRepo;
        this.workoutRepo = workoutRepo;
        this.dietRepo = dietRepo;
        this.sessionRepo = sessionRepo;
        this.classRepo = classRepo;
        this.branchRepo = branchRepo;
        this.orgRepo = orgRepo;
        this.logRepo = logRepo;
        this.orgContext = orgContext;
    }

    /** Active back-office membership in the org + the caller's trainer row. */
    private Trainer myTrainer(String orgId) {
        OrganizationMembership m = orgContext.requireBackoffice(orgId);
        AppUserPrincipal p = orgContext.principal();
        return trainerRepo.findByOrganizationIdAndUserId(orgId, p.uid())
                .filter(t -> orgContext.canSeeBranch(m, t.getBranchId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "no linked trainer profile"));
    }

    /** Effective read scope: membership branch pin wins, else the trainer's home branch. */
    private String branchScope(OrganizationMembership m, Trainer t) {
        String scoped = orgContext.readBranchScope(m);
        return scoped != null ? scoped : t.getBranchId();
    }

    private boolean inBranch(String branchScope, String entityBranch) {
        return branchScope == null
                || (entityBranch != null && entityBranch.equals(branchScope));
    }

    @GetMapping
    public Map<String, Object> profile(@RequestHeader("X-Org-Id") String orgId) {
        OrganizationMembership m = orgContext.requireBackoffice(orgId);
        AppUserPrincipal p = orgContext.principal();
        Trainer t = myTrainer(orgId);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", t.getId());
        out.put("organization_id", t.getOrganizationId());
        out.put("branch_id", t.getBranchId() != null ? t.getBranchId() : "");
        out.put("name", t.getName());
        out.put("email", t.getEmail() != null ? t.getEmail() : "");
        out.put("phone", t.getPhone() != null ? t.getPhone() : "");
        out.put("specialization", t.getSpecialization() != null ? t.getSpecialization() : "");
        out.put("experience", t.getExperience() != null ? t.getExperience() : "");
        out.put("location", t.getLocation() != null ? t.getLocation() : "");
        out.put("bio", t.getBio() != null ? t.getBio() : "");
        out.put("hourly_rate", t.getHourlyRate() != null ? t.getHourlyRate().toPlainString() : "");
        out.put("status", t.getStatus());
        out.put("org_role", m.getRole());
        orgRepo.findById(orgId).ifPresent(o -> out.put("organization_name",
                o.getName() != null ? o.getName() : ""));
        if (t.getBranchId() != null) {
            branchRepo.findById(t.getBranchId()).ifPresent(b -> out.put("branch_name",
                    b.getName() != null ? b.getName() : ""));
        }
        return out;
    }

    /**
     * Self-heal for trainers whose invitation redeemed before profile linkage
     * existed (or whose profile was created afterwards): links the caller's
     * verified token email to the single unlinked trainer row in this org
     * with a matching email. Idempotent — an already-linked profile returns
     * itself. Never reassigns a profile owned by another account.
     */
    @PostMapping("/claim")
    public Map<String, Object> claim(@RequestHeader("X-Org-Id") String orgId) {
        orgContext.requireBackoffice(orgId);
        AppUserPrincipal p = orgContext.principal();
        var existing = trainerRepo.findByOrganizationIdAndUserId(orgId, p.uid());
        if (existing.isPresent()) {
            return Map.of("id", existing.get().getId(), "linked", true);
        }
        String email = p.email();
        if (email == null || email.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "no verified email on account");
        }
        Trainer match = trainerRepo.findByOrganizationId(orgId).stream()
                .filter(t -> t.getUserId() == null)
                .filter(t -> t.getEmail() != null
                        && t.getEmail().trim().equalsIgnoreCase(email.trim()))
                .findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "no unlinked trainer profile matches this account email"));
        match.setUserId(p.uid());
        trainerRepo.save(match);
        SystemLog log = new SystemLog();
        log.setId(UUID.randomUUID().toString());
        log.setOrgId(orgId);
        log.setLevel("info");
        log.setAction("trainer.profile_claimed");
        log.setMessage("trainer=" + match.getId() + " uid=" + p.uid());
        log.setUserId(p.uid());
        log.setCreatedAt(Instant.now());
        logRepo.save(log);
        return Map.of("id", match.getId(), "linked", true);
    }

    /** Members assigned to this trainer (member.trainer_id), branch-scoped. */
    @GetMapping("/clients")
    public List<Map<String, Object>> clients(@RequestHeader("X-Org-Id") String orgId) {
        OrganizationMembership m = orgContext.requireBackoffice(orgId);
        Trainer t = myTrainer(orgId);
        String scope = branchScope(m, t);
        return memberRepo.findByOrganizationIdAndTrainerId(orgId, t.getId()).stream()
                .filter(mm -> inBranch(scope, mm.getBranchId()))
                .sorted(Comparator.comparing(Member::getName, Comparator.nullsLast(String::compareTo)))
                .map(mm -> {
                    Map<String, Object> row = new LinkedHashMap<String, Object>();
                    row.put("id", mm.getId());
                    row.put("name", mm.getName());
                    row.put("email", mm.getEmail() != null ? mm.getEmail() : "");
                    row.put("phone", mm.getPhone() != null ? mm.getPhone() : "");
                    row.put("status", mm.getStatus() != null ? mm.getStatus() : "");
                    row.put("membership_type", mm.getMembershipType() != null ? mm.getMembershipType() : "");
                    row.put("plan_name", mm.getPlanName() != null ? mm.getPlanName() : "");
                    row.put("expiry_date", mm.getExpiryDate() != null ? mm.getExpiryDate().toString() : "");
                    return row;
                }).toList();
    }

    /** Workout plans assigned to this trainer + diet plans of their clients. */
    @GetMapping("/plans")
    public Map<String, Object> plans(@RequestHeader("X-Org-Id") String orgId) {
        OrganizationMembership m = orgContext.requireBackoffice(orgId);
        Trainer t = myTrainer(orgId);
        String scope = branchScope(m, t);

        List<Map<String, Object>> workouts = workoutRepo.findByOrganizationId(orgId).stream()
                .filter(p -> t.getId().equals(p.getTrainerId()))
                .filter(p -> inBranch(scope, memberBranch(orgId, p.getMemberId())))
                .map(p -> {
                    Map<String, Object> row = new LinkedHashMap<String, Object>();
                    row.put("id", p.getId());
                    row.put("member_id", p.getMemberId() != null ? p.getMemberId() : "");
                    row.put("name", p.getName());
                    row.put("objective", p.getObjective() != null ? p.getObjective() : "");
                    row.put("level", p.getLevel() != null ? p.getLevel() : "");
                    row.put("weeks", p.getWeeks());
                    row.put("days_per_week", p.getDaysPerWeek());
                    return row;
                }).toList();

        Set<String> clientIds = new HashSet<>();
        memberRepo.findByOrganizationIdAndTrainerId(orgId, t.getId()).stream()
                .filter(mm -> inBranch(scope, mm.getBranchId()))
                .forEach(mm -> clientIds.add(mm.getId()));
        List<Map<String, Object>> diets = dietRepo.findByOrganizationId(orgId).stream()
                .filter(p -> p.getMemberId() != null && clientIds.contains(p.getMemberId()))
                .map(p -> {
                    Map<String, Object> row = new LinkedHashMap<String, Object>();
                    row.put("id", p.getId());
                    row.put("member_id", p.getMemberId());
                    row.put("date", p.getDate() != null ? p.getDate().toString() : "");
                    row.put("calories", p.getCalories());
                    row.put("goals", p.getGoals() != null ? p.getGoals() : "");
                    row.put("description", p.getDescription() != null ? p.getDescription() : "");
                    return row;
                }).toList();

        return Map.of("workout_plans", workouts, "diet_plans", diets);
    }

    /** PT sessions delivered by this trainer. */
    @GetMapping("/sessions")
    public List<Map<String, Object>> sessions(@RequestHeader("X-Org-Id") String orgId) {
        OrganizationMembership m = orgContext.requireBackoffice(orgId);
        Trainer t = myTrainer(orgId);
        String scope = branchScope(m, t);
        return sessionRepo.findByOrganizationId(orgId).stream()
                .filter(s -> t.getId().equals(s.getTrainerId()))
                .filter(s -> inBranch(scope, s.getBranchId()))
                .sorted(Comparator.comparing(PtSession::getScheduledDate,
                        Comparator.nullsLast(Comparator.naturalOrder())))
                .map(s -> {
                    Map<String, Object> row = new LinkedHashMap<String, Object>();
                    row.put("id", s.getId());
                    row.put("member_id", s.getMemberId() != null ? s.getMemberId() : "");
                    row.put("scheduled_date", s.getScheduledDate() != null ? s.getScheduledDate().toString() : "");
                    row.put("scheduled_time", s.getScheduledTime() != null ? s.getScheduledTime() : "");
                    row.put("status", s.getStatus() != null ? s.getStatus() : "");
                    row.put("notes", s.getNotes() != null ? s.getNotes() : "");
                    return row;
                }).toList();
    }

    /** Classes whose instructor name matches this trainer (instructor is a
     *  free-text field — best-effort association within the org/branch). */
    @GetMapping("/classes")
    public List<Map<String, Object>> classes(@RequestHeader("X-Org-Id") String orgId) {
        OrganizationMembership m = orgContext.requireBackoffice(orgId);
        Trainer t = myTrainer(orgId);
        String scope = branchScope(m, t);
        String name = t.getName() != null ? t.getName().trim().toLowerCase(Locale.ROOT) : "";
        if (name.isEmpty()) return List.of();
        return classRepo.findByOrganizationId(orgId).stream()
                .filter(c -> c.getInstructor() != null
                        && c.getInstructor().trim().toLowerCase(Locale.ROOT).equals(name))
                .filter(c -> inBranch(scope, c.getBranchId()))
                .map(c -> {
                    Map<String, Object> row = new LinkedHashMap<String, Object>();
                    row.put("id", c.getId());
                    row.put("name", c.getName());
                    row.put("schedule_time", c.getScheduleTime() != null ? c.getScheduleTime() : "");
                    row.put("capacity", c.getCapacity());
                    row.put("enrolled", c.getEnrolled());
                    row.put("status", c.getStatus());
                    return row;
                }).toList();
    }

    private String memberBranch(String orgId, String memberId) {
        if (memberId == null || memberId.isBlank()) return null;
        return memberRepo.findById(memberId)
                .filter(mm -> orgId.equals(mm.getOrganizationId()))
                .map(Member::getBranchId).orElse(null);
    }
}
