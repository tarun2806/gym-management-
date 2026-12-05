package com.gympro.api.repository;

import com.gympro.api.model.MemberInvitation;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface MemberInvitationRepository extends JpaRepository<MemberInvitation, String> {
    Optional<MemberInvitation> findByTokenHash(String tokenHash);
    List<MemberInvitation> findByOrganizationIdOrderByCreatedAtDesc(String orgId);

    // Locking reads (FOR UPDATE) are current reads: under REPEATABLE READ they
    // see rows committed while this transaction waited on the member-row lock,
    // which is what makes invite() dedupe correct for concurrent creates.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<MemberInvitation> findFirstByOrganizationIdAndMemberIdAndRedeemedAtIsNullAndRevokedAtIsNullAndExpiresAtAfterOrderByCreatedAtDesc(
            String organizationId, String memberId, java.time.Instant now);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<MemberInvitation> findFirstByOrganizationIdAndInviteEmailAndInviteRoleAndRedeemedAtIsNullAndRevokedAtIsNullAndExpiresAtAfterOrderByCreatedAtDesc(
            String organizationId, String inviteEmail, String inviteRole, java.time.Instant now);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<MemberInvitation> findFirstByOrganizationIdAndTrainerIdAndRedeemedAtIsNullAndRevokedAtIsNullAndExpiresAtAfterOrderByCreatedAtDesc(
            String organizationId, String trainerId, java.time.Instant now);

    @Modifying
    @Query("UPDATE MemberInvitation i SET i.redeemedBy = :uid, i.redeemedAt = :now " +
           "WHERE i.id = :id AND i.redeemedAt IS NULL AND i.revokedAt IS NULL AND i.expiresAt > :now")
    int redeem(@Param("id") String id, @Param("uid") String uid, @Param("now") Instant now);
}
