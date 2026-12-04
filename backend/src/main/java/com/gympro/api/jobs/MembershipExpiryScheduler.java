package com.gympro.api.jobs;

import com.gympro.api.auth.OrgContextService;
import com.gympro.api.model.Member;
import com.gympro.api.model.Organization;
import com.gympro.api.repository.MemberRepository;
import com.gympro.api.repository.OrganizationRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;

/**
 * Membership lifecycle job — port of the Express node-cron tasks.
 * Hourly: marks members whose expiry_date has passed as Inactive, and logs
 * members expiring tomorrow (email reminders wired when a mail service lands).
 *
 * "Today" is evaluated per organization in the organization's configured
 * timezone (Organization.timezone, default Asia/Kolkata) — not the server's
 * local date — so gyms in different zones expire on their own calendar day.
 * Runs hourly so every org is processed shortly after its local midnight.
 * Idempotent: only "Active" members are selected, so re-runs cannot
 * double-expire or duplicate side effects.
 */
@Component
public class MembershipExpiryScheduler {

    private static final Logger log = LoggerFactory.getLogger(MembershipExpiryScheduler.class);

    private final MemberRepository memberRepository;
    private final OrganizationRepository organizationRepository;
    private final OrgContextService orgContextService;

    public MembershipExpiryScheduler(MemberRepository memberRepository,
                                     OrganizationRepository organizationRepository,
                                     OrgContextService orgContextService) {
        this.memberRepository = memberRepository;
        this.organizationRepository = organizationRepository;
        this.orgContextService = orgContextService;
    }

    @Scheduled(cron = "0 0 * * * *")
    @Transactional
    public void expireMemberships() {
        int expiredCount = 0;
        for (Organization org : organizationRepository.findAll()) {
            LocalDate orgToday = LocalDate.now(orgContextService.orgZone(org.getId()));

            List<Member> expired = memberRepository
                    .findByOrganizationIdAndExpiryDateBeforeAndStatus(org.getId(), orgToday, "Active");
            expired.forEach(m -> m.setStatus("Inactive"));
            memberRepository.saveAll(expired);
            expiredCount += expired.size();

            List<Member> expiringTomorrow = memberRepository
                    .findByOrganizationIdAndExpiryDateAndStatus(org.getId(), orgToday.plusDays(1), "Active");
            expiringTomorrow.forEach(m ->
                    log.info("Membership expiring tomorrow: member={} org={}", m.getId(), m.getOrganizationId()));
        }
        if (expiredCount > 0) {
            log.info("Expired {} memberships", expiredCount);
        }
    }
}
