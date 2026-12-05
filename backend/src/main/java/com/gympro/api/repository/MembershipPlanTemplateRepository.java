package com.gympro.api.repository;

import com.gympro.api.model.MembershipPlanTemplate;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import java.util.List;
import java.util.Optional;

@Repository
public interface MembershipPlanTemplateRepository extends JpaRepository<MembershipPlanTemplate, String> {
    List<MembershipPlanTemplate> findByStatusOrderByNameAsc(String status);
    Optional<MembershipPlanTemplate> findByCode(String code);
    boolean existsByCode(String code);
}
