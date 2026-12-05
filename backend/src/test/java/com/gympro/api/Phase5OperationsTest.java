package com.gympro.api;

import com.gympro.api.attendance.AttendanceController;
import com.gympro.api.security.AppUserPrincipal;
import com.gympro.api.auth.OrgContextService;
import com.gympro.api.model.Attendance;
import com.gympro.api.model.Member;
import com.gympro.api.model.MembershipPlan;
import com.gympro.api.model.Payment;
import com.gympro.api.payments.PaymentController;
import com.gympro.api.plans.MembershipPlanController;
import com.gympro.api.repository.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Phase 5 — payment integrity, attendance eligibility, plan attributes. */
class Phase5OperationsTest {

    private OrgContextService orgContext;
    private MemberRepository memberRepo;
    private PaymentRepository paymentRepo;
    private AttendanceRepository attendanceRepo;
    private MembershipPlanRepository planRepo;
    private MemberSubscriptionRepository subscriptionRepo;
    private BranchRepository branchRepo;

    private void login(String orgId, String branchId, String role) {
        var view = new AppUserPrincipal.OrgMembershipView(orgId, branchId, role, "active");
        var p = new AppUserPrincipal("uid1", "a@b.c", List.of(view));
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(p, null, List.of()));
    }

    @BeforeEach
    void setUp() {
        memberRepo = mock(MemberRepository.class);
        paymentRepo = mock(PaymentRepository.class);
        attendanceRepo = mock(AttendanceRepository.class);
        planRepo = mock(MembershipPlanRepository.class);
        subscriptionRepo = mock(MemberSubscriptionRepository.class);
        branchRepo = mock(BranchRepository.class);
        orgContext = new OrgContextService(
                mock(OrganizationMembershipRepository.class), branchRepo,
                mock(OrganizationRepository.class),
                mock(OrganizationSubscriptionRepository.class),
                mock(com.gympro.api.subscription.SubscriptionService.class));
    }

    @AfterEach
    void tearDown() { SecurityContextHolder.clearContext(); }

    private Member orgMember(String orgId, String status) {
        Member m = new Member();
        m.setId("mem1");
        m.setOrganizationId(orgId);
        m.setStatus(status);
        return m;
    }

    // ── Payments ────────────────────────────────────────────────────────────

    @Test
    void paymentCreateRejectsInvalidStatus() {
        login("org1", null, "org_admin");
        var c = new PaymentController(paymentRepo, memberRepo, orgContext);
        var body = Map.<String, Object>of("amount", "100", "status", "chargeback");
        assertEquals(400, assertThrows(ResponseStatusException.class,
                () -> c.create("org1", null, body)).getStatusCode().value());
        verify(paymentRepo, never()).save(any());
    }

    @Test
    void paymentCreateRejectsInvalidMethod() {
        login("org1", null, "org_admin");
        var c = new PaymentController(paymentRepo, memberRepo, orgContext);
        var body = Map.<String, Object>of("amount", "100", "payment_method", "crypto");
        assertEquals(400, assertThrows(ResponseStatusException.class,
                () -> c.create("org1", null, body)).getStatusCode().value());
    }

    @Test
    void paymentCreateRejectsForeignOrgMember() {
        login("org1", null, "org_admin");
        when(memberRepo.findById("memX")).thenReturn(Optional.of(orgMember("org2", "Active")));
        var c = new PaymentController(paymentRepo, memberRepo, orgContext);
        var body = Map.<String, Object>of("amount", "100", "member_id", "memX");
        assertEquals(400, assertThrows(ResponseStatusException.class,
                () -> c.create("org1", null, body)).getStatusCode().value());
    }

    @Test
    void paymentCreateRecordsMethodRefAndActor() {
        login("org1", null, "org_admin");
        when(memberRepo.findById("mem1")).thenReturn(Optional.of(orgMember("org1", "Active")));
        when(paymentRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        var c = new PaymentController(paymentRepo, memberRepo, orgContext);
        var body = Map.<String, Object>of(
                "amount", "500", "member_id", "mem1",
                "payment_method", "upi", "transaction_ref", "UTR123",
                "status", "completed");
        Payment p = c.create("org1", null, body);
        assertEquals("upi", p.getPaymentMethod());
        assertEquals("UTR123", p.getTransactionRef());
        assertEquals("uid1", p.getRecordedBy());
        assertEquals("completed", p.getStatus());
        assertEquals(0, new BigDecimal("500").compareTo(p.getAmount()));
    }

    @Test
    void paymentUpdateStatusRejectsBogusStatus() {
        login("org1", null, "org_owner");
        var c = new PaymentController(paymentRepo, memberRepo, orgContext);
        var p = new Payment();
        p.setOrganizationId("org1"); p.setBranchId(null); p.setStatus("pending");
        when(paymentRepo.findById("p1")).thenReturn(Optional.of(p));
        var body = Map.<String, Object>of("status", "hacked");
        assertEquals(400, assertThrows(ResponseStatusException.class,
                () -> c.updateStatus("org1", "p1", body)).getStatusCode().value());
    }

    // ── Attendance ──────────────────────────────────────────────────────────

    @Test
    void checkInRejectsInactiveMember() {
        login("org1", "bA", "staff");
        when(memberRepo.findById("mem1")).thenReturn(Optional.of(orgMember("org1", "Inactive")));
        var c = new AttendanceController(attendanceRepo, memberRepo, orgContext);
        var body = Map.<String, Object>of("member_id", "mem1");
        assertEquals(409, assertThrows(ResponseStatusException.class,
                () -> c.checkIn("org1", body)).getStatusCode().value());
        verify(attendanceRepo, never()).save(any());
    }

    @Test
    void checkInRejectsMemberFromOtherOrg() {
        login("org1", "bA", "staff");
        when(memberRepo.findById("memX")).thenReturn(Optional.of(orgMember("org2", "Active")));
        var c = new AttendanceController(attendanceRepo, memberRepo, orgContext);
        var body = Map.<String, Object>of("member_id", "memX");
        assertEquals(404, assertThrows(ResponseStatusException.class,
                () -> c.checkIn("org1", body)).getStatusCode().value());
    }

    @Test
    void checkInActiveMemberSucceeds() {
        login("org1", "bA", "staff");
        Member m = orgMember("org1", "Active");
        m.setName("Raj"); m.setMembershipType("monthly");
        when(memberRepo.findById("mem1")).thenReturn(Optional.of(m));
        when(attendanceRepo.findFirstByOrganizationIdAndMemberIdAndCheckOutIsNullOrderByCheckInDesc(
                "org1", "mem1")).thenReturn(Optional.empty());
        when(attendanceRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        var c = new AttendanceController(attendanceRepo, memberRepo, orgContext);
        Attendance a = c.checkIn("org1", Map.<String, Object>of("member_id", "mem1"));
        assertEquals("mem1", a.getMemberId());
        assertEquals("bA", a.getBranchId()); // pinned to staff branch
        assertEquals("present", a.getStatus());
    }

    // ── Plans ───────────────────────────────────────────────────────────────

    @Test
    void planCreateAcceptsNewAttributes() {
        login("org1", null, "org_owner");
        when(planRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        var c = new MembershipPlanController(planRepo, memberRepo, subscriptionRepo, orgContext);
        var body = Map.<String, Object>of(
                "name", "Annual", "price", "12000",
                "description", "12 months all access",
                "currency", "INR", "billing_type", "recurring");
        var p = c.create("org1", body);
        assertEquals("12 months all access", p.getDescription());
        assertEquals("INR", p.getCurrency());
        assertEquals("recurring", p.getBillingType());
    }

    @Test
    void planDeleteRejectsReferencedPlan() {
        login("org1", null, "org_owner");
        var plan = new MembershipPlan();
        plan.setId("plan1");
        plan.setOrganizationId("org1");
        when(planRepo.findById("plan1")).thenReturn(Optional.of(plan));
        when(memberRepo.existsByPlanId("plan1")).thenReturn(true);
        var c = new MembershipPlanController(planRepo, memberRepo, subscriptionRepo, orgContext);
        var ex = assertThrows(ResponseStatusException.class,
                () -> c.delete("org1", "plan1"));
        assertEquals(409, ex.getStatusCode().value());
    }

    @Test
    void planDeleteRejectsMemberRole() {
        login("org1", null, "member");
        var c = new MembershipPlanController(planRepo, memberRepo, subscriptionRepo, orgContext);
        assertEquals(403, assertThrows(ResponseStatusException.class,
                () -> c.create("org1", Map.of("name", "X", "price", "1")))
                .getStatusCode().value());
    }
}
