package com.gympro.api.plans;

import com.gympro.api.model.MembershipPlan;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;

/**
 * Server-authoritative plan pricing. All money math uses BigDecimal — never
 * floating point. The payable price is the discount price only while a
 * configured offer window is live; otherwise the original price applies.
 */
public final class PlanPricing {

    private PlanPricing() { }

    /** Offer window check: null bounds mean unbounded on that side. */
    public static boolean offerWindowActive(MembershipPlan p, Instant now) {
        if (p.getOfferStartAt() != null && now.isBefore(p.getOfferStartAt())) return false;
        if (p.getOfferEndAt() != null && !now.isBefore(p.getOfferEndAt())) return false;
        return true;
    }

    /** A discount only applies when a discount price exists AND the window is live. */
    public static boolean offerActive(MembershipPlan p, Instant now) {
        return p.getDiscountPrice() != null
                && p.getDiscountPrice().signum() > 0
                && offerWindowActive(p, now);
    }

    /** What a customer pays at {@code now}: discount inside a live offer, else original. */
    public static BigDecimal payablePrice(MembershipPlan p, Instant now) {
        if (offerActive(p, now)) return p.getDiscountPrice();
        return p.getPrice();
    }

    /** (original - payable) / original * 100, rounded to 2dp; 0 when no live discount. */
    public static BigDecimal discountPercent(MembershipPlan p, Instant now) {
        if (!offerActive(p, now) || p.getPrice() == null
                || p.getPrice().signum() <= 0) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        BigDecimal pct = p.getPrice().subtract(p.getDiscountPrice())
                .multiply(BigDecimal.valueOf(100))
                .divide(p.getPrice(), 4, RoundingMode.HALF_UP);
        return pct.setScale(2, RoundingMode.HALF_UP).stripTrailingZeros();
    }

    /** Absolute saving at {@code now}; 0 when no live discount. */
    public static BigDecimal savings(MembershipPlan p, Instant now) {
        if (!offerActive(p, now)) return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        return p.getPrice().subtract(p.getDiscountPrice()).setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * Validation shared by create/update: original price mandatory & > 0;
     * discount optional, must be > 0 and strictly below original; offer end
     * must be after offer start when both are set.
     */
    public static void validate(MembershipPlan p) {
        if (p.getPrice() == null || p.getPrice().signum() <= 0) {
            throw new IllegalArgumentException("price must be greater than zero");
        }
        if (p.getDiscountPrice() != null) {
            if (p.getDiscountPrice().signum() <= 0) {
                throw new IllegalArgumentException("discount_price must be greater than zero");
            }
            if (p.getDiscountPrice().compareTo(p.getPrice()) >= 0) {
                throw new IllegalArgumentException("discount_price must be lower than price");
            }
        }
        if (p.getOfferStartAt() != null && p.getOfferEndAt() != null
                && !p.getOfferEndAt().isAfter(p.getOfferStartAt())) {
            throw new IllegalArgumentException("offer_end_at must be after offer_start_at");
        }
        if (p.getMemberCapacity() != null && p.getMemberCapacity() < 1) {
            throw new IllegalArgumentException("member_capacity must be at least 1");
        }
        if (p.getVisitLimit() != null && p.getVisitLimit() < 0) {
            throw new IllegalArgumentException("visit_limit cannot be negative");
        }
    }
}
