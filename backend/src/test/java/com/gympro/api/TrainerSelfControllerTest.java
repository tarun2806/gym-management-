package com.gympro.api;

import com.gympro.api.auth.OrgContextService;
import com.gympro.api.model.*;
import com.gympro.api.repository.*;
import com.gympro.api.security.AppUserPrincipal;
import com.gympro.api.trainers.TrainerSelfController;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

/**
 * Trainer self-service scoping: the /api/me/trainer endpoints must resolve
 * the caller's own trainer row inside the requested org and return only
 * data assigned to that trainer — never org-wide or cross-tenant rows.
 */
class TrainerSelfControllerTest {

    private TrainerRepository trainerRepo;
    private MemberRepository memberRepo;
    private WorkoutPlanRepository workoutRepo;
    private DietPlanRepository dietRepo;
    private PtSessionRepository sessionRepo;
    private GymClassRepository classRepo;
    private BranchRepository branchRepo;
    private OrganizationRepository orgRepo;
    private OrganizationMembershipRepository memberShipRepo;
    private OrganizationSubscriptionRepository subRepo;
    private com.gympro.api.subscription.SubscriptionService subService;
    private TrainerSelfController controller;

    @BeforeEach
    void setUp() {
        trainerRepo = mock(TrainerRepository.class);
        memberRepo = mock(MemberRepository.class);
        workoutRepo = mock(WorkoutPlanRepository.class);
        dietRepo = mock(DietPlanRepository.class);
        sessionRepo = mock(PtSessionRepository.class);
        classRepo = mock(GymClassRepository.class);
        branchRepo = mock(BranchRepository.class);
        orgRepo = mock(OrganizationRepository.class);
        memberShipRepo = mock(OrganizationMembershipRepository.class);
        subRepo = mock(OrganizationSubscriptionRepository.class);
        subService = mock(com.gympro.api.subscription.SubscriptionService.class);
        controller = new TrainerSelfController(trainerRepo, memberRepo, workoutRepo,
                dietRepo, sessionRepo, classRepo, branchRepo, orgRepo,
                mock(SystemLogRepository.class),
                new OrgContextService(memberShipRepo, branchRepo, orgRepo, subRepo, subService));
    }

    @AfterEach
    void tearDown() { SecurityContextHolder.clearContext(); }

    private void login(String uid, String orgId, String branchId, String role) {
        var view = new AppUserPrincipal.OrgMembershipView(orgId, branchId, role, "active");
        var p = new AppUserPrincipal(uid, "t@x.com", List.of(view));
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(p, null, List.of()));
    }

    private Trainer trainer(String orgId, String branchId) {
        var t = new Trainer();
        t.setId("tr1"); t.setOrganizationId(orgId); t.setBranchId(branchId);
        t.setName("Coach One"); t.setEmail("coach@x.com"); t.setStatus("Active");
        t.setSpecialization("Strength");
        t.setUserId("uid-t");
        return t;
    }

    private Member member(String id, String orgId, String branchId, String trainerId) {
        var m = new Member();
        m.setId(id); m.setOrganizationId(orgId); m.setBranchId(branchId);
        m.setName("Member " + id); m.setStatus("Active"); m.setTrainerId(trainerId);
        return m;
    }

    private void stubHappyPath() {
        when(orgRepo.findById("org1")).thenReturn(Optional.of(org()));
        when(branchRepo.findById("br1")).thenReturn(Optional.of(branch()));
    }

    private Organization org() {
        var o = new Organization();
        o.setId("org1"); o.setName("Power Gym");
        return o;
    }

    private Branch branch() {
        var b = new Branch();
        b.setId("br1"); b.setName("Main Branch");
        return b;
    }

    @Test void profileReturnsOwnTrainerRowWithOrgAndBranchNames() {
        login("uid-t", "org1", null, "trainer");
        stubHappyPath();
        when(trainerRepo.findByOrganizationIdAndUserId("org1", "uid-t"))
                .thenReturn(Optional.of(trainer("org1", "br1")));

        var res = controller.profile("org1");

        assertEquals("tr1", res.get("id"));
        assertEquals("Coach One", res.get("name"));
        assertEquals("Power Gym", res.get("organization_name"));
        assertEquals("Main Branch", res.get("branch_name"));
        assertEquals("trainer", res.get("org_role"));
    }

    @Test void profile404WhenNoLinkedTrainerProfile() {
        login("uid-t", "org1", null, "trainer");
        when(trainerRepo.findByOrganizationIdAndUserId("org1", "uid-t"))
                .thenReturn(Optional.empty());
        var ex = assertThrows(ResponseStatusException.class, () -> controller.profile("org1"));
        assertEquals(404, ex.getStatusCode().value());
    }

    @Test void memberRoleCannotAccessTrainerEndpoints() {
        login("uid-m", "org1", null, "member");
        var ex = assertThrows(ResponseStatusException.class, () -> controller.profile("org1"));
        assertEquals(403, ex.getStatusCode().value());
        verify(trainerRepo, never()).findByOrganizationIdAndUserId(any(), any());
    }

    @Test void crossOrgTrainerProfileIsNotResolved() {
        login("uid-t", "org1", null, "trainer");
        // uid-t is a trainer in org2 only — org1 lookup must miss.
        when(trainerRepo.findByOrganizationIdAndUserId("org1", "uid-t"))
                .thenReturn(Optional.empty());
        var ex = assertThrows(ResponseStatusException.class,
                () -> controller.clients("org1"));
        assertEquals(404, ex.getStatusCode().value());
        verify(trainerRepo).findByOrganizationIdAndUserId("org1", "uid-t");
        verify(trainerRepo, never()).findByOrganizationIdAndUserId("org2", "uid-t");
    }

    @Test void clientsReturnsOnlyMembersAssignedToThisTrainer() {
        login("uid-t", "org1", null, "trainer");
        var t = trainer("org1", "br1");
        when(trainerRepo.findByOrganizationIdAndUserId("org1", "uid-t"))
                .thenReturn(Optional.of(t));
        when(memberRepo.findByOrganizationIdAndTrainerId("org1", "tr1"))
                .thenReturn(List.of(member("m1", "org1", "br1", "tr1"),
                        member("m2", "org1", "br2", "tr1")));

        var rows = controller.clients("org1");

        // trainer's home branch br1 scopes the read — br2 member hidden
        assertEquals(1, rows.size());
        assertEquals("m1", rows.get(0).get("id"));
    }

    @Test void plansReturnsOnlyThisTrainersWorkoutsAndClientDiets() {
        login("uid-t", "org1", null, "trainer");
        var t = trainer("org1", "br1");
        when(trainerRepo.findByOrganizationIdAndUserId("org1", "uid-t"))
                .thenReturn(Optional.of(t));
        var mine = new WorkoutPlan();
        mine.setId("w1"); mine.setOrganizationId("org1"); mine.setTrainerId("tr1");
        mine.setMemberId("m1"); mine.setName("Strength Block");
        var other = new WorkoutPlan();
        other.setId("w2"); other.setOrganizationId("org1"); other.setTrainerId("tr2");
        other.setMemberId("m9"); other.setName("Other Coach Plan");
        when(workoutRepo.findByOrganizationId("org1")).thenReturn(List.of(mine, other));
        when(memberRepo.findByOrganizationIdAndTrainerId("org1", "tr1"))
                .thenReturn(List.of(member("m1", "org1", "br1", "tr1")));
        var dietMine = new DietPlan();
        dietMine.setId("d1"); dietMine.setOrganizationId("org1"); dietMine.setMemberId("m1");
        dietMine.setDate(LocalDate.of(2026, 1, 1)); dietMine.setCalories(2000);
        var dietOther = new DietPlan();
        dietOther.setId("d2"); dietOther.setOrganizationId("org1"); dietOther.setMemberId("m9");
        when(dietRepo.findByOrganizationId("org1")).thenReturn(List.of(dietMine, dietOther));
        when(memberRepo.findById("m1")).thenReturn(Optional.of(member("m1", "org1", "br1", "tr1")));

        var res = controller.plans("org1");

        @SuppressWarnings("unchecked")
        var workouts = (List<Map<String, Object>>) res.get("workout_plans");
        @SuppressWarnings("unchecked")
        var diets = (List<Map<String, Object>>) res.get("diet_plans");
        assertEquals(1, workouts.size());
        assertEquals("w1", workouts.get(0).get("id"));
        assertEquals(1, diets.size());
        assertEquals("d1", diets.get(0).get("id"));
    }

    @Test void sessionsReturnsOnlyThisTrainersSessions() {
        login("uid-t", "org1", null, "trainer");
        var t = trainer("org1", "br1");
        when(trainerRepo.findByOrganizationIdAndUserId("org1", "uid-t"))
                .thenReturn(Optional.of(t));
        var mine = new PtSession();
        mine.setId("s1"); mine.setOrganizationId("org1"); mine.setTrainerId("tr1");
        mine.setMemberId("m1"); mine.setBranchId("br1");
        mine.setScheduledDate(LocalDate.of(2026, 1, 5)); mine.setStatus("scheduled");
        var other = new PtSession();
        other.setId("s2"); other.setOrganizationId("org1"); other.setTrainerId("tr2");
        other.setMemberId("m2"); other.setBranchId("br1");
        when(sessionRepo.findByOrganizationId("org1")).thenReturn(List.of(mine, other));

        var rows = controller.sessions("org1");

        assertEquals(1, rows.size());
        assertEquals("s1", rows.get(0).get("id"));
    }

    @Test void claimLinksUnlinkedTrainerByVerifiedEmail() {
        login("uid-t", "org1", null, "trainer");
        var t = trainer("org1", "br1");
        t.setUserId(null);
        t.setEmail("T@X.com"); // case-insensitive match against token email t@x.com
        when(trainerRepo.findByOrganizationIdAndUserId("org1", "uid-t"))
                .thenReturn(Optional.empty());
        when(trainerRepo.findByOrganizationId("org1")).thenReturn(List.of(t));
        when(trainerRepo.save(any())).thenAnswer(i -> i.getArgument(0));

        var res = controller.claim("org1");

        assertEquals("tr1", res.get("id"));
        assertEquals("uid-t", t.getUserId());
        verify(trainerRepo).save(t);
    }

    @Test void claimIsIdempotentForAlreadyLinkedProfile() {
        login("uid-t", "org1", null, "trainer");
        var t = trainer("org1", "br1");
        when(trainerRepo.findByOrganizationIdAndUserId("org1", "uid-t"))
                .thenReturn(Optional.of(t));

        var res = controller.claim("org1");

        assertEquals("tr1", res.get("id"));
        verify(trainerRepo, never()).save(any());
    }

    @Test void claim404WhenNoEmailMatch() {
        login("uid-x", "org1", null, "trainer");
        when(trainerRepo.findByOrganizationIdAndUserId("org1", "uid-x"))
                .thenReturn(Optional.empty());
        when(trainerRepo.findByOrganizationId("org1"))
                .thenReturn(List.of(trainer("org1", "br1"))); // email coach@x.com ≠ t@x.com
        var ex = assertThrows(ResponseStatusException.class, () -> controller.claim("org1"));
        assertEquals(404, ex.getStatusCode().value());
    }

    @Test void claimNeverReassignsProfileOwnedByAnotherUser() {
        login("uid-t", "org1", null, "trainer");
        var owned = trainer("org1", "br1");
        owned.setUserId("uid-other");
        owned.setEmail("t@x.com"); // email matches but profile is already owned
        when(trainerRepo.findByOrganizationIdAndUserId("org1", "uid-t"))
                .thenReturn(Optional.empty());
        when(trainerRepo.findByOrganizationId("org1")).thenReturn(List.of(owned));
        // owned.userId != null → filtered out of candidates → 404, never stolen
        var ex = assertThrows(ResponseStatusException.class, () -> controller.claim("org1"));
        assertEquals(404, ex.getStatusCode().value());
        assertEquals("uid-other", owned.getUserId());
        verify(trainerRepo, never()).save(any());
    }

    @Test void classesMatchOnlyByInstructorNameWithinScope() {
        login("uid-t", "org1", null, "trainer");
        var t = trainer("org1", "br1");
        when(trainerRepo.findByOrganizationIdAndUserId("org1", "uid-t"))
                .thenReturn(Optional.of(t));
        var mine = new GymClass();
        mine.setId("c1"); mine.setOrganizationId("org1"); mine.setBranchId("br1");
        mine.setName("HIIT"); mine.setInstructor("coach one"); mine.setCapacity(10); mine.setEnrolled(4);
        var other = new GymClass();
        other.setId("c2"); other.setOrganizationId("org1"); other.setBranchId("br1");
        other.setName("Yoga"); other.setInstructor("Someone Else");
        var otherBranch = new GymClass();
        otherBranch.setId("c3"); otherBranch.setOrganizationId("org1"); otherBranch.setBranchId("br2");
        otherBranch.setName("Boxing"); otherBranch.setInstructor("Coach One");
        when(classRepo.findByOrganizationId("org1"))
                .thenReturn(List.of(mine, other, otherBranch));

        var rows = controller.classes("org1");

        assertEquals(1, rows.size());
        assertEquals("c1", rows.get(0).get("id"));
    }
}
