package com.gympro.api;

import com.gympro.api.attendance.AttendanceController;
import com.gympro.api.auth.OrgContextService;
import com.gympro.api.model.Attendance;
import com.gympro.api.repository.AttendanceRepository;
import com.gympro.api.repository.BranchRepository;
import com.gympro.api.repository.MemberRepository;
import com.gympro.api.repository.OrganizationMembershipRepository;
import com.gympro.api.repository.OrganizationRepository;
import com.gympro.api.repository.OrganizationSubscriptionRepository;
import com.gympro.api.security.AppUserPrincipal;
import com.gympro.api.subscription.SubscriptionService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Check-out endpoint: valid session, invalid targets, and repeat checkout. */
class AttendanceCheckoutTest {

    private AttendanceRepository attendanceRepo;
    private AttendanceController controller;

    private void login(String orgId, String branchId, String role) {
        var view = new AppUserPrincipal.OrgMembershipView(orgId, branchId, role, "active");
        var p = new AppUserPrincipal("uid1", "a@b.c", List.of(view));
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(p, null, List.of()));
    }

    private Attendance openSession(String orgId, String branchId) {
        Attendance a = new Attendance();
        a.setId("att1");
        a.setOrganizationId(orgId);
        a.setBranchId(branchId);
        a.setMemberId("m1");
        a.setCheckIn(LocalDateTime.now().minusHours(1));
        a.setCheckOut(null);
        return a;
    }

    @BeforeEach
    void setUp() {
        attendanceRepo = mock(AttendanceRepository.class);
        controller = new AttendanceController(attendanceRepo, mock(MemberRepository.class),
                new OrgContextService(mock(OrganizationMembershipRepository.class),
                        mock(BranchRepository.class), mock(OrganizationRepository.class),
                        mock(OrganizationSubscriptionRepository.class), mock(SubscriptionService.class)));
    }

    @AfterEach
    void tearDown() { SecurityContextHolder.clearContext(); }

    @Test
    void validCheckOutSetsTimestampAndSaves() {
        login("org1", null, "staff");
        Attendance a = openSession("org1", null);
        when(attendanceRepo.findById("att1")).thenReturn(Optional.of(a));
        when(attendanceRepo.save(any())).thenAnswer(i -> i.getArgument(0));

        Attendance result = controller.checkOut("org1", "att1");

        assertNotNull(result.getCheckOut());
        assertTrue(result.getCheckOut().isAfter(a.getCheckIn()));
        verify(attendanceRepo).save(a);
    }

    @Test
    void checkOutRejectsUnknownOrCrossOrgRecord() {
        login("org1", null, "staff");
        // Record belongs to a different org — must look like 404, not leak existence.
        Attendance foreign = openSession("org2", null);
        when(attendanceRepo.findById("att1")).thenReturn(Optional.of(foreign));
        var ex = assertThrows(ResponseStatusException.class,
                () -> controller.checkOut("org1", "att1"));
        assertEquals(404, ex.getStatusCode().value());
        verify(attendanceRepo, never()).save(any());
    }

    @Test
    void checkOutRejectsBranchOutsideCallerScope() {
        login("org1", "branchA", "staff");
        Attendance otherBranch = openSession("org1", "branchB");
        when(attendanceRepo.findById("att1")).thenReturn(Optional.of(otherBranch));
        var ex = assertThrows(ResponseStatusException.class,
                () -> controller.checkOut("org1", "att1"));
        assertEquals(404, ex.getStatusCode().value());
        verify(attendanceRepo, never()).save(any());
    }

    @Test
    void checkOutRejectsNonOpsRole() {
        // 'member' role is not in the allowed checkout roles.
        login("org1", null, "member");
        var ex = assertThrows(ResponseStatusException.class,
                () -> controller.checkOut("org1", "att1"));
        assertEquals(403, ex.getStatusCode().value());
        verifyNoInteractions(attendanceRepo);
    }

    @Test
    void repeatedCheckOutReturnsConflict() {
        login("org1", null, "org_owner");
        Attendance a = openSession("org1", null);
        a.setCheckOut(LocalDateTime.now());
        when(attendanceRepo.findById("att1")).thenReturn(Optional.of(a));

        var ex = assertThrows(ResponseStatusException.class,
                () -> controller.checkOut("org1", "att1"));
        assertEquals(409, ex.getStatusCode().value());
        verify(attendanceRepo, never()).save(any());
    }
}
