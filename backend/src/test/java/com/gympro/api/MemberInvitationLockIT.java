package com.gympro.api;

import com.gympro.api.model.MemberInvitation;
import com.gympro.api.repository.MemberInvitationRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies the invitation dedupe finders actually emit locking reads
 * (SELECT ... FOR UPDATE) against real MySQL — required so dedupe sees
 * rows committed while a concurrent invite waited on the member-row lock
 * under REPEATABLE READ. This does not itself prove end-to-end concurrency;
 * it proves the queries Hibernate generates carry the lock.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@TestPropertySource(properties = "logging.level.org.hibernate.SQL=DEBUG")
@ExtendWith(OutputCaptureExtension.class)
class MemberInvitationLockIT {

    @DynamicPropertySource
    static void itDatasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url",
                () -> "jdbc:mysql://localhost:3307/gympro_it?createDatabaseIfNotExist=true&useSSL=false&allowPublicKeyRetrieval=true");
        registry.add("spring.datasource.username", () -> "gympro");
        registry.add("spring.datasource.password", () -> "gympro");
    }

    private final CapturedOutput output;

    MemberInvitationLockIT(CapturedOutput output) {
        this.output = output;
    }

    @Autowired MemberInvitationRepository inviteRepo;
    @Autowired TestEntityManager em;

    @Test
    void dedupeFindersIssueForUpdateLockingReads() {
        Instant now = Instant.now();
        var inv = new MemberInvitation();
        inv.setId("lock-it-inv-1");
        inv.setTokenHash("a".repeat(64));
        inv.setOrganizationId("lock-it-org");
        inv.setMemberId("lock-it-mem");
        inv.setInviteRole("member");
        inv.setInviteEmail("lock-it@x.com");
        inv.setInvitedBy("lock-it-staff");
        inv.setExpiresAt(now.plus(7, ChronoUnit.DAYS));
        em.persist(inv);
        em.flush();

        Instant future = now.plusSeconds(60);
        inviteRepo.findFirstByOrganizationIdAndMemberIdAndRedeemedAtIsNullAndRevokedAtIsNullAndExpiresAtAfterOrderByCreatedAtDesc(
                "lock-it-org", "lock-it-mem", future);
        inviteRepo.findFirstByOrganizationIdAndInviteEmailAndInviteRoleAndRedeemedAtIsNullAndRevokedAtIsNullAndExpiresAtAfterOrderByCreatedAtDesc(
                "lock-it-org", "lock-it@x.com", "member", future);
        em.flush();

        String sql = output.getAll().toLowerCase();
        long forUpdateCount = sql.lines().filter(l -> l.contains("for update")).count();
        assertTrue(forUpdateCount >= 2,
                "expected both dedupe finders to emit SELECT ... FOR UPDATE, saw " + forUpdateCount);
    }
}
