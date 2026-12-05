package com.gympro.api.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.math.BigDecimal;
import java.time.Instant;

/**
 * Global, read-only membership template managed by GymPro platform admins.
 * Organizations import copies into their own membership_plans — templates
 * are never shared mutable records.
 */
@Entity
@Table(name = "membership_plan_templates")
@Getter @Setter
public class MembershipPlanTemplate {

    @Id @Column(length = 36)
    private String id;

    @Column(nullable = false, unique = true, length = 50)
    private String code;

    @Column(nullable = false)
    private String name;

    @Column(name = "short_description", length = 500)
    private String shortDescription;

    @Column(columnDefinition = "text")
    private String description;

    @Column(columnDefinition = "json")
    private String benefits;

    @Column(name = "reference_price", nullable = false, precision = 12, scale = 2)
    private BigDecimal referencePrice;

    @Column(length = 10)
    private String currency = "INR";

    @Column(name = "duration_value", nullable = false)
    private Integer durationValue;

    @Column(name = "duration_unit", nullable = false, length = 20)
    private String durationUnit;

    @Column(name = "member_capacity", nullable = false)
    private Integer memberCapacity = 1;

    @Column(name = "access_type", length = 30, nullable = false)
    private String accessType = "full";

    @Column(name = "visit_limit")
    private Integer visitLimit;

    @Column(nullable = false)
    private Integer version = 1;

    @Column(nullable = false, length = 20)
    private String status = "active";

    @Column(name = "created_at")
    private Instant createdAt;

    @Column(name = "updated_at")
    private Instant updatedAt;
}
