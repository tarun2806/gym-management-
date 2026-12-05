package com.gympro.api.repository;

import com.gympro.api.model.OnboardingRequest;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.Optional;

public interface OnboardingRequestRepository extends JpaRepository<OnboardingRequest, String> {
    Page<OnboardingRequest> findByStatusOrderByCreatedAtDesc(String status, Pageable pageable);
    Page<OnboardingRequest> findAllByOrderByCreatedAtDesc(Pageable pageable);
    /** Duplicate detection: same kind + normalized email + normalized org name + open status. */
    List<OnboardingRequest> findByKindAndEmailNormalizedAndOrgNameNormalizedAndStatusIn(
            String kind, String emailNormalized, String orgNameNormalized, List<String> statuses);
    Optional<OnboardingRequest> findByActivationKeyId(String activationKeyId);

    /** Row lock for key issuance — serializes concurrent issue-key calls. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from OnboardingRequest r where r.id = :id")
    Optional<OnboardingRequest> findByIdForUpdate(@Param("id") String id);

    // ---- Platform admin queries ----
    Page<OnboardingRequest> findByKindOrderByCreatedAtDesc(String kind, Pageable pageable);
    Page<OnboardingRequest> findByKindAndStatusOrderByCreatedAtDesc(String kind, String status, Pageable pageable);
    Page<OnboardingRequest> findByKindAndStatusInOrderByCreatedAtDesc(String kind, List<String> statuses, Pageable pageable);
    long countByKind(String kind);
    long countByKindAndStatus(String kind, String status);

    @org.springframework.data.jpa.repository.Query(
            "SELECT r FROM OnboardingRequest r WHERE r.kind = :kind AND (" +
            "LOWER(r.fullName) LIKE LOWER(CONCAT('%', :q, '%')) OR " +
            "LOWER(r.organizationName) LIKE LOWER(CONCAT('%', :q, '%')) OR " +
            "LOWER(r.email) LIKE LOWER(CONCAT('%', :q, '%')))")
    Page<OnboardingRequest> searchByKind(@org.springframework.data.repository.query.Param("kind") String kind,
                                         @org.springframework.data.repository.query.Param("q") String q,
                                         Pageable pageable);

    @org.springframework.data.jpa.repository.Query(
            "SELECT r FROM OnboardingRequest r WHERE r.kind = :kind AND r.status IN :statuses AND (" +
            "LOWER(r.fullName) LIKE LOWER(CONCAT('%', :q, '%')) OR " +
            "LOWER(r.organizationName) LIKE LOWER(CONCAT('%', :q, '%')) OR " +
            "LOWER(r.email) LIKE LOWER(CONCAT('%', :q, '%'))) " +
            "ORDER BY r.createdAt DESC")
    Page<OnboardingRequest> searchByKindAndStatuses(@org.springframework.data.repository.query.Param("kind") String kind,
                                                    @org.springframework.data.repository.query.Param("statuses") List<String> statuses,
                                                    @org.springframework.data.repository.query.Param("q") String q,
                                                    Pageable pageable);
}
