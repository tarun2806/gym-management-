package com.gympro.api.repository;

import com.gympro.api.model.Member;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Repository
public interface MemberRepository extends JpaRepository<Member, String> {

    List<Member> findByOrganizationIdOrderByCreatedAtDesc(String organizationId);
    List<Member> findByOrganizationIdAndBranchIdOrderByCreatedAtDesc(String organizationId, String branchId);

    Page<Member> findByOrganizationId(String organizationId, Pageable pageable);
    Page<Member> findByOrganizationIdAndBranchId(String organizationId, String branchId, Pageable pageable);

    List<Member> findByOrganizationIdAndTrainerId(String organizationId, String trainerId);
    List<Member> findByOrganizationIdAndBranchIdAndTrainerId(String organizationId, String branchId, String trainerId);
    List<Member> findByOrganizationIdAndStatus(String organizationId, String status);
    List<Member> findByOrganizationIdAndBranchIdAndStatus(String organizationId, String branchId, String status);

    // account_status is the authoritative access state — never filter on the
    // legacy status column for active/suspended decisions.
    List<Member> findByOrganizationIdAndAccountStatus(String organizationId, String accountStatus);
    List<Member> findByOrganizationIdAndBranchIdAndAccountStatus(String organizationId, String branchId, String accountStatus);
    long countByOrganizationIdAndAccountStatus(String organizationId, String accountStatus);
    long countByOrganizationIdAndBranchIdAndAccountStatus(String organizationId, String branchId, String accountStatus);

    long countByOrganizationId(String organizationId);

    long countByOrganizationIdAndBranchId(String organizationId, String branchId);

    List<Member> findByOrganizationIdAndExpiryDateBefore(String organizationId, LocalDate date);
    List<Member> findByOrganizationIdAndBranchIdAndExpiryDateBefore(String organizationId, String branchId, LocalDate date);

    List<Member> findByOrganizationIdAndExpiryDate(String organizationId, LocalDate date);
    List<Member> findByOrganizationIdAndBranchIdAndExpiryDate(String organizationId, String branchId, LocalDate date);

    // Cross-org queries for the scheduled expiry job.
    List<Member> findByExpiryDateBeforeAndStatus(LocalDate date, String status);

    List<Member> findByExpiryDateAndStatus(LocalDate date, String status);

    // Per-org queries so expiry uses each organization's local date.
    List<Member> findByOrganizationIdAndExpiryDateBeforeAndStatus(String organizationId, LocalDate date, String status);

    List<Member> findByOrganizationIdAndExpiryDateAndStatus(String organizationId, LocalDate date, String status);

    Optional<Member> findByUserId(String userId);

    /** Row lock for invitation dedupe — serializes concurrent invite creates. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select m from Member m where m.id = :id")
    Optional<Member> findByIdForUpdate(@Param("id") String id);

    boolean existsByPlanId(String planId);
}
