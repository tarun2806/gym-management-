package com.gympro.api.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "payments")
@Getter @Setter
public class Payment {

    @Id @Column(length = 36)
    private String id;

    @Column(name = "organization_id", nullable = false, length = 36)
    private String organizationId;

    @Column(name = "branch_id", length = 36)
    private String branchId;

    @Column(name = "member_id", length = 36)
    private String memberId;

    @Column(nullable = false)
    private BigDecimal amount;

    private String type;

    @Column(nullable = false, length = 20)
    private String status = "completed";

    private String note;

    @Column(name = "plan_id", length = 36)
    private String planId;

    @Column(name = "plan_name")
    private String planName;

    @Column(name = "period_start")
    private LocalDate periodStart;

    @Column(name = "period_end")
    private LocalDate periodEnd;

    @Column(name = "razorpay_order_id", length = 100)
    private String razorpayOrderId;

    @Column(name = "razorpay_payment_id", length = 100)
    private String razorpayPaymentId;

    @Column(name = "payment_method", length = 30)
    private String paymentMethod;

    @Column(name = "transaction_ref", length = 100)
    private String transactionRef;

    @Column(name = "recorded_by", length = 36)
    private String recordedBy;

    @Column(name = "idempotency_key", length = 64)
    private String idempotencyKey;

    @Column(name = "request_hash", length = 64)
    private String requestHash;

    @Column(name = "verified_by", length = 36)
    private String verifiedBy;

    @Column(name = "verified_at")
    private Instant verifiedAt;

    @Column(name = "member_subscription_id", length = 36)
    private String memberSubscriptionId;

    /** Set when this payment settles an invoice — never carries plan_id, so it cannot activate a membership. */
    @Column(name = "invoice_id", length = 36)
    private String invoiceId;

    /** True for owner-confirmed pre-GymPro payments — excluded from current-period revenue. */
    @Column(name = "is_historical", nullable = false)
    private boolean historical = false;

    /** Original payment date for historical confirmations; null = recorded-at time. */
    @Column(name = "paid_at")
    private java.time.LocalDateTime paidAt;

    /** Set only when a PENDING payment is cancelled — completed payments are never cancelled here. */
    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Column(name = "cancelled_by", length = 36)
    private String cancelledBy;

    @Column(name = "cancel_reason", length = 500)
    private String cancelReason;

    @Column(name = "created_at")
    private Instant createdAt;
}
