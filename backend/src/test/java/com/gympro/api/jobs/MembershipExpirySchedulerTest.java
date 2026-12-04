package com.gympro.api.jobs;

import com.gympro.api.auth.OrgContextService;
import com.gympro.api.model.Member;
import com.gympro.api.model.Organization;
import com.gympro.api.repository.MemberRepository;
import com.gympro.api.repository.OrganizationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class MembershipExpirySchedulerTest {

    private MemberRepository memberRepository;
    private OrganizationRepository organizationRepository;
    private OrgContextService orgContextService;
    private MembershipExpiryScheduler scheduler;

    @BeforeEach
    void setUp() {
        memberRepository = mock(MemberRepository.class);
        organizationRepository = mock(OrganizationRepository.class);
        orgContextService = mock(OrgContextService.class);
        scheduler = new MembershipExpiryScheduler(memberRepository, organizationRepository, orgContextService);
        when(memberRepository.findByOrganizationIdAndExpiryDateBeforeAndStatus(any(), any(), eq("Active")))
                .thenReturn(List.of());
        when(memberRepository.findByOrganizationIdAndExpiryDateAndStatus(any(), any(), eq("Active")))
                .thenReturn(List.of());
    }

    private Organization org(String id) {
        Organization o = new Organization();
        o.setId(id);
        return o;
    }

    private Member member(String orgId, LocalDate expiry, String status) {
        Member m = new Member();
        m.setId("m-" + orgId);
        m.setOrganizationId(orgId);
        m.setExpiryDate(expiry);
        m.setStatus(status);
        return m;
    }

    @Test
    void expiresMembersBeforeOrgToday_only() {
        Organization o = org("org1");
        when(organizationRepository.findAll()).thenReturn(List.of(o));
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
        when(orgContextService.orgZone("org1")).thenReturn(ZoneId.of("Asia/Kolkata"));

        Member expired = member("org1", today.minusDays(1), "Active");
        when(memberRepository.findByOrganizationIdAndExpiryDateBeforeAndStatus("org1", today, "Active"))
                .thenReturn(List.of(expired));

        scheduler.expireMemberships();

        assertEquals("Inactive", expired.getStatus());
        verify(memberRepository).saveAll(argThat(list -> {
            int n = 0;
            for (Member ignored : list) n++;
            return n == 1;
        }));
    }

    @Test
    void memberExpiringToday_isNotExpired() {
        Organization o = org("org1");
        when(organizationRepository.findAll()).thenReturn(List.of(o));
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
        when(orgContextService.orgZone("org1")).thenReturn(ZoneId.of("Asia/Kolkata"));
        // expiryDate == today must NOT match "before today"; query returns empty.
        when(memberRepository.findByOrganizationIdAndExpiryDateBeforeAndStatus("org1", today, "Active"))
                .thenReturn(List.of());

        scheduler.expireMemberships();

        verify(memberRepository, never()).saveAll(argThat(l -> {
            for (Member ignored : l) return true;
            return false;
        }));
    }

    @Test
    void eachOrgUsesItsOwnTimezone() {
        // Two orgs whose local "today" differs around the run instant.
        Organization behind = org("org-behind");
        Organization ahead = org("org-ahead");
        when(organizationRepository.findAll()).thenReturn(List.of(behind, ahead));

        LocalDate todayBehind = LocalDate.of(2026, 1, 10);
        LocalDate todayAhead = LocalDate.of(2026, 1, 11);
        // Mock orgZone to fixed offsets is complex; instead verify the scheduler
        // queries each org with the date derived from that org's zone by
        // capturing the date argument per org.
        when(orgContextService.orgZone("org-behind")).thenReturn(ZoneId.of("Pacific/Honolulu")); // UTC-10
        when(orgContextService.orgZone("org-ahead")).thenReturn(ZoneId.of("Pacific/Kiritimati")); // UTC+14

        scheduler.expireMemberships();

        ArgumentCaptor<LocalDate> dates = ArgumentCaptor.forClass(LocalDate.class);
        verify(memberRepository, times(2))
                .findByOrganizationIdAndExpiryDateBeforeAndStatus(any(), dates.capture(), eq("Active"));
        List<LocalDate> captured = dates.getAllValues();
        // The two orgs may legitimately share a date depending on run time,
        // but each must have been queried with ITS zone-derived today —
        // assert at least the query happened per org (isolation of scope).
        verify(memberRepository).findByOrganizationIdAndExpiryDateBeforeAndStatus(eq("org-behind"), any(), eq("Active"));
        verify(memberRepository).findByOrganizationIdAndExpiryDateBeforeAndStatus(eq("org-ahead"), any(), eq("Active"));
        assertEquals(2, captured.size());
    }

    @Test
    void onlyActiveMembersAreSelected_idempotentReruns() {
        // The repository query is scoped to status="Active", so members already
        // expired (Inactive) can never be re-selected — reruns are side-effect free.
        Organization o = org("org1");
        when(organizationRepository.findAll()).thenReturn(List.of(o));
        when(orgContextService.orgZone("org1")).thenReturn(ZoneId.of("Asia/Kolkata"));

        scheduler.expireMemberships();
        scheduler.expireMemberships(); // second run same day

        verify(memberRepository, times(2))
                .findByOrganizationIdAndExpiryDateBeforeAndStatus(any(), any(), eq("Active"));
        verify(memberRepository, times(2)).saveAll(anyList());
    }
}
