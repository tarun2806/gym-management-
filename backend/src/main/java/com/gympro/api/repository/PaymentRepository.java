package com.gympro.api.repository;

import com.gympro.api.model.Payment;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import java.util.List;
import java.util.Optional;

@Repository
public interface PaymentRepository extends JpaRepository<Payment, String> {
    List<Payment> findByOrganizationId(String organizationId);
    Page<Payment> findByOrganizationIdOrderByCreatedAtDesc(String organizationId, Pageable pageable);
    Page<Payment> findByOrganizationIdAndBranchIdOrderByCreatedAtDesc(String organizationId, String branchId, Pageable pageable);
    Page<Payment> findByMemberIdOrderByCreatedAtDesc(String memberId, Pageable pageable);
    Optional<Payment> findByRazorpayPaymentId(String razorpayPaymentId);
    Optional<Payment> findByOrganizationIdAndIdempotencyKey(String organizationId, String idempotencyKey);

    /** All ledger rows settling a given invoice (any status). */
    List<Payment> findByInvoiceId(String invoiceId);

    /** Completed-payment revenue since an instant, optionally branch-scoped. */
    @Query("SELECT COALESCE(SUM(p.amount), 0) FROM Payment p WHERE p.organizationId = :orgId "
            + "AND p.status = 'completed' AND p.createdAt >= :from "
            + "AND (:branch IS NULL OR p.branchId = :branch)")
    java.math.BigDecimal sumCompletedRevenue(@Param("orgId") String orgId,
                                             @Param("from") java.time.Instant from,
                                             @Param("branch") String branch);

    /** Count of pending payments, optionally branch-scoped. */
    @Query("SELECT COUNT(p) FROM Payment p WHERE p.organizationId = :orgId AND p.status = 'pending' "
            + "AND (:branch IS NULL OR p.branchId = :branch)")
    long countPending(@Param("orgId") String orgId, @Param("branch") String branch);

    /**
     * Latest pending membership payment for a member+plan — used to collapse
     * accidental duplicate purchase submissions into the original record.
     */
    @Query("SELECT p FROM Payment p WHERE p.organizationId = :orgId AND p.memberId = :memberId "
            + "AND p.planId = :planId AND p.status = 'pending' "
            + "ORDER BY p.createdAt DESC")
    List<Payment> findPendingForMemberPlan(@Param("orgId") String orgId,
                                           @Param("memberId") String memberId,
                                           @Param("planId") String planId);
}
