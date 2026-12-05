package com.gympro.api.subscription;

import com.gympro.api.model.SubscriptionPlan;
import com.gympro.api.repository.SubscriptionPlanRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.DefaultApplicationArguments;

import java.math.BigDecimal;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Idempotent official-plan seeding — codes, prices, conflicts, reruns. */
class PlanSeedRunnerTest {

    private SubscriptionPlanRepository repo;
    private PlanSeedRunner runner;

    @BeforeEach
    void setUp() {
        repo = mock(SubscriptionPlanRepository.class);
        when(repo.findByCode(any())).thenReturn(Optional.empty());
        when(repo.findByNameIgnoreCase(any())).thenReturn(Optional.empty());
        when(repo.save(any(SubscriptionPlan.class))).thenAnswer(inv -> inv.getArgument(0));
        runner = new PlanSeedRunner(repo, true);
    }

    @Test
    void seedsThreeOfficialPlansWithApprovedPrices() {
        runner.run(new DefaultApplicationArguments());

        ArgumentCaptor<SubscriptionPlan> cap = ArgumentCaptor.forClass(SubscriptionPlan.class);
        verify(repo, times(3)).save(cap.capture());
        var plans = cap.getAllValues();

        var starter = plans.stream().filter(p -> "starter".equals(p.getCode())).findFirst().orElseThrow();
        var pro = plans.stream().filter(p -> "professional".equals(p.getCode())).findFirst().orElseThrow();
        var ent = plans.stream().filter(p -> "enterprise".equals(p.getCode())).findFirst().orElseThrow();

        assertEquals(new BigDecimal("999"), starter.getMonthlyPrice());
        assertEquals(new BigDecimal("9990"), starter.getAnnualPrice());
        assertEquals(new BigDecimal("1999"), pro.getMonthlyPrice());
        assertEquals(new BigDecimal("19990"), pro.getAnnualPrice());
        assertEquals(new BigDecimal("3999"), ent.getMonthlyPrice());
        assertEquals(new BigDecimal("39990"), ent.getAnnualPrice());

        for (var p : plans) {
            assertEquals("INR", p.getCurrency());
            assertEquals("active", p.getStatus());
            assertEquals(365, p.getDurationDays());
            assertTrue(p.getTrialEligible());
            assertTrue(p.getFeatures().contains("max_branches"));
            // Annual = 10 × monthly (two months free).
            assertEquals(0, p.getAnnualPrice().compareTo(p.getMonthlyPrice().multiply(new BigDecimal("10"))));
        }
        assertTrue(starter.getFeatures().contains("\"max_branches\":1"));
        assertTrue(pro.getFeatures().contains("\"max_branches\":3"));
        assertTrue(ent.getFeatures().contains("\"max_branches\":10"));
    }

    @Test
    void rerunUpdatesExistingCodedPlansWithoutDuplicates() {
        SubscriptionPlan existing = new SubscriptionPlan();
        existing.setId("keep-this-id");
        existing.setCode("starter");
        existing.setName("Starter");
        existing.setStatus("inactive"); // admin deactivated — must be preserved
        when(repo.findByCode("starter")).thenReturn(Optional.of(existing));

        runner.run(new DefaultApplicationArguments());

        // starter updated in place (same id), pro+enterprise inserted.
        ArgumentCaptor<SubscriptionPlan> cap = ArgumentCaptor.forClass(SubscriptionPlan.class);
        verify(repo, times(3)).save(cap.capture());
        SubscriptionPlan savedStarter = cap.getAllValues().stream()
                .filter(p -> "starter".equals(p.getCode())).findFirst().orElseThrow();
        assertEquals("keep-this-id", savedStarter.getId());
        assertEquals("inactive", savedStarter.getStatus()); // status preserved
        assertEquals(new BigDecimal("999"), savedStarter.getMonthlyPrice());
    }

    @Test
    void nameConflictWithDifferentCodeIsSkippedNotReplaced() {
        SubscriptionPlan custom = new SubscriptionPlan();
        custom.setId("custom-id");
        custom.setCode("custom-code");
        custom.setName("Starter"); // admin's own plan happens to share the name
        when(repo.findByCode("starter")).thenReturn(Optional.empty());
        when(repo.findByNameIgnoreCase("Starter")).thenReturn(Optional.of(custom));

        runner.run(new DefaultApplicationArguments());

        // starter skipped; professional + enterprise still seeded (2 saves).
        verify(repo, times(2)).save(any(SubscriptionPlan.class));
        verify(repo, never()).save(argThat(p -> "starter".equals(p.getCode())));
    }

    @Test
    void disabledByDefaultDoesNothing() {
        PlanSeedRunner off = new PlanSeedRunner(repo, false);
        off.run(new DefaultApplicationArguments());
        verify(repo, never()).save(any());
        verify(repo, never()).findByCode(any());
    }
}
