package com.gympro.api.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "membership_plans")
@Getter @Setter
public class MembershipPlan {

    @Id @Column(length = 36)
    private String id;

    @Column(name = "organization_id", nullable = false, length = 36)
    private String organizationId;

    @Column(nullable = false)
    private String name;

    /** Original/list price — never the discounted amount. */
    @Column(nullable = false)
    private BigDecimal price;

    /** Optional promotional price; must be lower than {@link #price}. */
    @Column(name = "discount_price", precision = 12, scale = 2)
    private BigDecimal discountPrice;

    @Column(name = "offer_title", length = 200)
    private String offerTitle;

    @Column(name = "offer_description", columnDefinition = "text")
    private String offerDescription;

    @Column(name = "offer_start_at")
    private Instant offerStartAt;

    @Column(name = "offer_end_at")
    private Instant offerEndAt;

    private String duration;

    @Column(name = "duration_value")
    private Integer durationValue;

    @Column(name = "duration_unit", length = 20)
    private String durationUnit;

    @Column(columnDefinition = "json")
    private String features;

    /** Structured benefit list (JSON array of strings). */
    @Column(columnDefinition = "json")
    private String benefits;

    @Column(name = "short_description", length = 500)
    private String shortDescription;

    @Column(columnDefinition = "text")
    private String description;

    @Column(length = 10)
    private String currency = "INR";

    @Column(name = "billing_type", length = 20)
    private String billingType = "one_time";

    /** active | inactive | draft (draft = imported template, not yet published). */
    @Column(nullable = false, length = 20)
    private String status = "active";

    @Column(name = "is_featured", nullable = false)
    private Boolean featured = false;

    /** full | restricted | off_peak — informational access classification. */
    @Column(name = "access_type", length = 30, nullable = false)
    private String accessType = "full";

    @Column(name = "visit_limit")
    private Integer visitLimit;

    /** Linked members allowed: 1 single, 2 couple, 4 family (configurable). */
    @Column(name = "member_capacity", nullable = false)
    private Integer memberCapacity = 1;

    /** Provenance for template imports — null for custom plans. */
    @Column(name = "source_template_id", length = 36)
    private String sourceTemplateId;

    @Column(name = "source_template_version")
    private Integer sourceTemplateVersion;

    @Column(name = "created_at")
    private Instant createdAt;

    @Column(name = "updated_at")
    private Instant updatedAt;

    // ---- Computed pricing (serialized for API consumers; never persisted) ----

    /** Whether the promotional window covers {@code now}. */
    @Transient
    public boolean isOfferActive() {
        return com.gympro.api.plans.PlanPricing.offerActive(this, Instant.now());
    }

    /** Price a customer pays right now (discount only inside a live offer). */
    @Transient
    public BigDecimal getPayablePrice() {
        return com.gympro.api.plans.PlanPricing.payablePrice(this, Instant.now());
    }

    /** Percentage saved vs original price, 0 when no live discount. */
    @Transient
    public BigDecimal getDiscountPercent() {
        return com.gympro.api.plans.PlanPricing.discountPercent(this, Instant.now());
    }

    /** Absolute savings vs original price, 0 when no live discount. */
    @Transient
    public BigDecimal getSavingsAmount() {
        return com.gympro.api.plans.PlanPricing.savings(this, Instant.now());
    }
}
