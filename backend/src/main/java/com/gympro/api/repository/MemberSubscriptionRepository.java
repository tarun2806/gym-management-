package com.gympro.api.repository;

import com.gympro.api.model.MemberSubscription;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface MemberSubscriptionRepository extends JpaRepository<MemberSubscription, String> {
    List<MemberSubscription> findByOrganizationIdOrderByCreatedAtDesc(String organizationId);
    List<MemberSubscription> findByMemberIdOrderByCreatedAtDesc(String memberId);
    List<MemberSubscription> findByOrganizationIdAndMemberIdOrderByCreatedAtDesc(String organizationId, String memberId);
    Optional<MemberSubscription> findFirstByMemberIdAndStatusOrderByCreatedAtDesc(String memberId, String status);

    boolean existsByPlanId(String planId);
}
