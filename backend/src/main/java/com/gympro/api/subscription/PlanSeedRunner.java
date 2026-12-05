package com.gympro.api.subscription;

import com.gympro.api.model.SubscriptionPlan;
import com.gympro.api.repository.SubscriptionPlanRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Idempotent seeder for the three official GymPro plans. Disabled by default —
 * enable explicitly per environment via {@code app.plans.seed-enabled=true}
 * (env: APP_PLANS_SEED_ENABLED). Safe to run repeatedly:
 *
 * <ul>
 *   <li>Plans are matched by stable {@code code} — reruns update the same rows,
 *       never create duplicates and never change plan ids (existing
 *       organization_subscriptions.plan_id references stay valid).</li>
 *   <li>If a plan with the same NAME but a different/missing code exists, the
 *       seed logs a conflict and skips — it never silently replaces custom
 *       admin-created plans.</li>
 *   <li>Plan {@code status} is preserved on update so an admin's
 *       activate/deactivate choice is not reverted by reseeding.</li>
 * </ul>
 *
 * Prices are owner-approved: annual = 10 × monthly (two months free).
 * Limits/entitlements are proposal metadata — enforcement is NOT implemented.
 */
@Component
public class PlanSeedRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(PlanSeedRunner.class);

    private final SubscriptionPlanRepository planRepository;
    private final boolean enabled;

    private record PlanSpec(String code, String name, String description,
                            String monthly, String annual, String featuresJson) {}

    private static final List<PlanSpec> SPECS = List.of(
            new PlanSpec("starter", "Starter",
                    "Independent gyms and single-branch businesses.",
                    "999", "9990",
                    "{\"max_branches\":1,\"max_active_members\":300,\"max_staff_accounts\":5,"
                            + "\"entitlements\":[\"member management\",\"membership management\","
                            + "\"membership renewals\",\"attendance tracking\",\"basic dashboard\","
                            + "\"basic reports\",\"standard support\"]}"),
            new PlanSpec("professional", "Professional",
                    "Growing gyms with multiple branches.",
                    "1999", "19990",
                    "{\"max_branches\":3,\"max_active_members\":1000,\"max_staff_accounts\":20,"
                            + "\"entitlements\":[\"everything in Starter\",\"trainer management\","
                            + "\"class scheduling\",\"workout and diet plans\",\"advanced reports\","
                            + "\"multi-branch management\",\"priority support\"]}"),
            new PlanSpec("enterprise", "Enterprise",
                    "Established gym businesses and multi-branch operators.",
                    "3999", "39990",
                    "{\"max_branches\":10,\"max_active_members\":5000,\"max_staff_accounts\":100,"
                            + "\"entitlements\":[\"everything in Professional\","
                            + "\"centralized multi-branch operations\","
                            + "\"advanced role and permission management\","
                            + "\"consolidated reporting\",\"priority onboarding\",\"priority support\"]}"));

    public PlanSeedRunner(SubscriptionPlanRepository planRepository,
                          @Value("${app.plans.seed-enabled:false}") boolean enabled) {
        this.planRepository = planRepository;
        this.enabled = enabled;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!enabled) return;
        int created = 0, updated = 0, skipped = 0;
        for (PlanSpec spec : SPECS) {
            switch (apply(spec)) {
                case CREATED -> created++;
                case UPDATED -> updated++;
                case SKIPPED -> skipped++;
            }
        }
        log.info("Plan seed complete: {} created, {} updated, {} skipped (conflict)", created, updated, skipped);
    }

    private enum Result { CREATED, UPDATED, SKIPPED }

    private Result apply(PlanSpec spec) {
        var byCode = planRepository.findByCode(spec.code());
        if (byCode.isPresent()) {
            SubscriptionPlan p = byCode.get();
            // Update commercial fields; preserve id, status and created_at.
            p.setName(spec.name());
            p.setDescription(spec.description());
            p.setMonthlyPrice(new BigDecimal(spec.monthly()));
            p.setAnnualPrice(new BigDecimal(spec.annual()));
            p.setCurrency("INR");
            p.setBillingInterval("BOTH");
            p.setDurationDays(365);
            p.setTrialEligible(true);
            p.setFeatures(spec.featuresJson());
            p.setUpdatedAt(Instant.now());
            planRepository.save(p);
            return Result.UPDATED;
        }
        var nameClash = planRepository.findByNameIgnoreCase(spec.name());
        if (nameClash.isPresent()) {
            log.warn("Plan seed conflict: a plan named '{}' exists with code '{}' — skipping '{}'",
                    spec.name(), nameClash.get().getCode(), spec.code());
            return Result.SKIPPED;
        }
        SubscriptionPlan p = new SubscriptionPlan();
        p.setId(UUID.randomUUID().toString());
        p.setCode(spec.code());
        p.setName(spec.name());
        p.setDescription(spec.description());
        p.setMonthlyPrice(new BigDecimal(spec.monthly()));
        p.setAnnualPrice(new BigDecimal(spec.annual()));
        p.setCurrency("INR");
        p.setBillingInterval("BOTH");
        p.setDurationDays(365);
        p.setTrialEligible(true);
        p.setFeatures(spec.featuresJson());
        p.setStatus("active");
        p.setCreatedAt(Instant.now());
        p.setUpdatedAt(Instant.now());
        planRepository.save(p);
        return Result.CREATED;
    }
}
