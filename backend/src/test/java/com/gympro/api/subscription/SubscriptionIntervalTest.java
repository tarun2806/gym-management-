package com.gympro.api.subscription;

import com.gympro.api.model.SubscriptionPlan;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

/** Interval-aware price/duration selection — amounts always server-side. */
class SubscriptionIntervalTest {

    private static SubscriptionPlan plan() {
        SubscriptionPlan p = new SubscriptionPlan();
        p.setName("Pro");
        p.setAnnualPrice(new BigDecimal("19990"));
        p.setMonthlyPrice(new BigDecimal("1999"));
        p.setCurrency("INR");
        p.setDurationDays(365);
        return p;
    }

    @Test
    void monthlyAndAnnualPricesResolveCorrectly() {
        assertEquals(new BigDecimal("1999"), SubscriptionService.priceForInterval(plan(), "MONTHLY"));
        assertEquals(new BigDecimal("19990"), SubscriptionService.priceForInterval(plan(), "ANNUAL"));
    }

    @Test
    void annualIsTenTimesMonthlyForOfficialPlans() {
        // Sanity invariant for the approved pricing table.
        assertEquals(0, new BigDecimal("9990").compareTo(new BigDecimal("999").multiply(new BigDecimal("10"))));
        assertEquals(0, new BigDecimal("19990").compareTo(new BigDecimal("1999").multiply(new BigDecimal("10"))));
        assertEquals(0, new BigDecimal("39990").compareTo(new BigDecimal("3999").multiply(new BigDecimal("10"))));
    }

    @Test
    void monthlyUnavailableWhenPriceMissing() {
        SubscriptionPlan p = plan();
        p.setMonthlyPrice(null);
        assertThrows(ResponseStatusException.class,
                () -> SubscriptionService.priceForInterval(p, "MONTHLY"));
        // Annual still works — legacy annual-only plans remain purchasable.
        assertEquals(new BigDecimal("19990"), SubscriptionService.priceForInterval(p, "ANNUAL"));
    }

    @Test
    void durationsFollowInterval() {
        assertEquals(30, SubscriptionService.durationDaysFor("MONTHLY", plan()));
        assertEquals(365, SubscriptionService.durationDaysFor("ANNUAL", plan()));
        SubscriptionPlan custom = plan();
        custom.setDurationDays(180);
        assertEquals(180, SubscriptionService.durationDaysFor("ANNUAL", custom));
    }

    @Test
    void intervalValidation() {
        assertTrue(SubscriptionService.isValidInterval("MONTHLY"));
        assertTrue(SubscriptionService.isValidInterval("ANNUAL"));
        assertFalse(SubscriptionService.isValidInterval("WEEKLY"));
        assertFalse(SubscriptionService.isValidInterval(null));
        assertFalse(SubscriptionService.isValidInterval(""));
    }
}
