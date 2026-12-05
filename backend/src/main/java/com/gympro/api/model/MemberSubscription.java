package com.gympro.api.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/**
 * Normalized membership-subscription history (Phase 6). One row per
 * subscription period — renewals and plan changes append new rows while
 * Member.planId/planName/expiryDate remain the denormalized "current"
 * pointer for backward compatibility.
 */
@Entity
@Table(name = "member_subscriptions")
@Getter @Setter
public class MemberSubscription {

    @Id @Column(length = 36)
    private String id;

    @Column(name = "organization_id", nullable = false, length = 36)
    private String organizationId;

    @Column(name = "branch_id", length = 36)
    private String branchId;

    @Column(name = "member_id", nullable = false, length = 36)
    private String memberId;

    @Column(name = "plan_id", length = 36)
    private String planId;

    @Column(name = "plan_name")
    private String planName;

    /** Amount actually paid (offer-aware at enrollment time). */
    @Column(precision = 12, scale = 2)
    private BigDecimal price;

    /** Plan list price at enrollment — preserved even if the plan is edited later. */
    @Column(name = "original_price", precision = 12, scale = 2)
    private BigDecimal originalPrice;

    /** Discount applied at enrollment (original − paid); null/0 when none. */
    @Column(name = "discount_amount", precision = 12, scale = 2)
    private BigDecimal discountAmount;

    @Column(name = "offer_title", length = 200)
    private String offerTitle;

    @Column(length = 10)
    private String currency = "INR";

    @Column(nullable = false, length = 20)
    private String status = "active";

    @Column(name = "start_date")
    private LocalDate startDate;

    @Column(name = "end_date")
    private LocalDate endDate;

    @Column(name = "payment_id", length = 36)
    private String paymentId;

    /** Lifecycle kind: new | renewal | upgrade | downgrade. */
    @Column(nullable = false, length = 20)
    private String kind = "new";

    @Column(name = "created_by", length = 36)
    private String createdBy;

    @Column(name = "created_at")
    private Instant createdAt;
}
