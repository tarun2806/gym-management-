package com.gympro.api;

import com.gympro.api.model.Member;
import com.gympro.api.model.MemberInvitation;
import com.gympro.api.model.MemberSubscription;
import com.gympro.api.model.Organization;
import com.gympro.api.model.Payment;
import com.gympro.api.model.Trainer;
import com.gympro.api.model.User;
import com.gympro.api.repository.MemberInvitationRepository;
import com.gympro.api.repository.MemberRepository;
import com.gympro.api.repository.MemberSubscriptionRepository;
import com.gympro.api.repository.OrganizationRepository;
import com.gympro.api.repository.PaymentRepository;
import com.gympro.api.repository.TrainerRepository;
import com.gympro.api.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies the V24 foreign keys and trainer uniqueness constraint are actually
 * enforced by the migrated schema — orphan writes must fail at the database,
 * not just in application code. Runs against the disposable gympro_it schema.
 */
@SpringBootTest
@Transactional
class FkIntegrityTest {

    @DynamicPropertySource
    static void itDatasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url",
                () -> "jdbc:mysql://localhost:3307/gympro_it?createDatabaseIfNotExist=true&useSSL=false&allowPublicKeyRetrieval=true");
        registry.add("spring.datasource.username", () -> "gympro");
        registry.add("spring.datasource.password", () -> "gympro");
    }

    @Autowired OrganizationRepository organizationRepository;
    @Autowired UserRepository userRepository;
    @Autowired MemberRepository memberRepository;
    @Autowired MemberSubscriptionRepository subscriptionRepository;
    @Autowired MemberInvitationRepository invitationRepository;
    @Autowired PaymentRepository paymentRepository;
    @Autowired TrainerRepository trainerRepository;

    private String orgId;
    private String userId;
    private String memberId;

    @BeforeEach
    void seed() {
        orgId = UUID.randomUUID().toString();
        userId = UUID.randomUUID().toString();
        memberId = UUID.randomUUID().toString();

        User u = new User();
        u.setId(userId);
        u.setEmail(userId + "@test.local");
        u.setStatus("active");
        userRepository.save(u);

        Organization o = new Organization();
        o.setId(orgId);
        o.setName("FK Test Org");
        o.setSlug("fk-" + UUID.randomUUID().toString().substring(0, 8));
        o.setOwnerId(userId);
        o.setStatus("active");
        organizationRepository.save(o);

        Member m = new Member();
        m.setId(memberId);
        m.setOrganizationId(orgId);
        m.setName("FK Member");
        m.setStatus("Active");
        m.setAccountStatus("ACTIVE");
        memberRepository.save(m);
    }

    @Test
    void memberSubscriptionRejectsOrphanMember() {
        MemberSubscription s = new MemberSubscription();
        s.setId(UUID.randomUUID().toString());
        s.setOrganizationId(orgId);
        s.setMemberId("mem-does-not-exist");
        s.setStatus("active");
        assertThrows(DataIntegrityViolationException.class,
                () -> subscriptionRepository.saveAndFlush(s));
    }

    @Test
    void memberSubscriptionRejectsOrphanOrganization() {
        MemberSubscription s = new MemberSubscription();
        s.setId(UUID.randomUUID().toString());
        s.setOrganizationId("org-does-not-exist");
        s.setMemberId(memberId);
        s.setStatus("active");
        assertThrows(DataIntegrityViolationException.class,
                () -> subscriptionRepository.saveAndFlush(s));
    }

    @Test
    void memberSubscriptionAcceptsValidReferences() {
        MemberSubscription s = new MemberSubscription();
        s.setId(UUID.randomUUID().toString());
        s.setOrganizationId(orgId);
        s.setMemberId(memberId);
        s.setStatus("active");
        s.setCreatedBy(userId);
        assertDoesNotThrow(() -> subscriptionRepository.saveAndFlush(s));
    }

    @Test
    void invitationRejectsOrphanTrainer() {
        MemberInvitation i = new MemberInvitation();
        i.setId(UUID.randomUUID().toString());
        i.setTokenHash(UUID.randomUUID().toString().replace("-", ""));
        i.setOrganizationId(orgId);
        i.setTrainerId("trainer-does-not-exist");
        i.setInviteRole("trainer");
        i.setInvitedBy(userId);
        i.setExpiresAt(Instant.now().plus(1, ChronoUnit.DAYS));
        assertThrows(DataIntegrityViolationException.class,
                () -> invitationRepository.saveAndFlush(i));
    }

    @Test
    void paymentRejectsOrphanVerifiedBy() {
        Payment p = new Payment();
        p.setId(UUID.randomUUID().toString());
        p.setOrganizationId(orgId);
        p.setMemberId(memberId);
        p.setAmount(new BigDecimal("100.00"));
        p.setStatus("completed");
        p.setVerifiedBy("user-does-not-exist");
        assertThrows(DataIntegrityViolationException.class,
                () -> paymentRepository.saveAndFlush(p));
    }

    @Test
    void duplicateTrainerUserOrgRejected() {
        Trainer t1 = new Trainer();
        t1.setId(UUID.randomUUID().toString());
        t1.setOrganizationId(orgId);
        t1.setName("Coach One");
        t1.setStatus("Active");
        t1.setUserId(userId);
        trainerRepository.saveAndFlush(t1);

        Trainer t2 = new Trainer();
        t2.setId(UUID.randomUUID().toString());
        t2.setOrganizationId(orgId);
        t2.setName("Coach Duplicate");
        t2.setStatus("Active");
        t2.setUserId(userId);
        assertThrows(DataIntegrityViolationException.class,
                () -> trainerRepository.saveAndFlush(t2));
    }
}
