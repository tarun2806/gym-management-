package com.gympro.api.plans;

import com.gympro.api.repository.MembershipPlanRepository;
import com.gympro.api.model.MembershipPlan;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Seeds the 10 starter membership plans for a brand-new organization.
 * Runs only when the org has zero plans — never overwrites owner edits and
 * is safe to call repeatedly (idempotent by count check + transaction).
 */
@Service
public class MembershipPlanSeedService {

    private record Seed(String name, String price, String duration,
                        int durationValue, String durationUnit,
                        int capacity, String accessType, Integer visitLimit,
                        List<String> benefits, String description) { }

    private static final List<Seed> STARTERS = List.of(
            new Seed("Day Pass", "199", "1 day", 1, "day", 1, "full", null,
                    List.of("Gym floor access", "Locker access"),
                    "Single-day gym access."),
            new Seed("Weekly Pass", "599", "7 days", 7, "day", 1, "full", null,
                    List.of("Gym floor access", "Group classes"),
                    "Seven-day unlimited access."),
            new Seed("Student Membership", "999", "1 month", 1, "month", 1, "full", null,
                    List.of("Gym floor access", "Group classes", "Student discount"),
                    "Discounted plan for students."),
            new Seed("Off-Peak Membership", "999", "1 month", 1, "month", 1, "restricted", 20,
                    List.of("Off-peak gym access", "Locker access"),
                    "Budget-friendly off-peak access."),
            new Seed("Monthly Membership", "1499", "1 month", 1, "month", 1, "full", null,
                    List.of("Gym floor access", "Group classes", "Locker access"),
                    "Standard monthly membership."),
            new Seed("Quarterly Membership", "3999", "3 months", 3, "month", 1, "full", null,
                    List.of("Gym floor access", "Group classes", "Locker access"),
                    "Three months of full access."),
            new Seed("Half-Yearly Membership", "6999", "6 months", 6, "month", 1, "full", null,
                    List.of("Gym floor access", "Group classes", "Priority booking", "Locker access"),
                    "Six months of full access."),
            new Seed("Annual Membership", "11999", "12 months", 12, "month", 1, "full", null,
                    List.of("Gym floor access", "Group classes", "Priority booking", "Guest passes", "Locker access"),
                    "Twelve months of full access."),
            new Seed("Couple Membership", "2499", "1 month", 1, "month", 2, "full", null,
                    List.of("Gym floor access", "Group classes", "Locker access"),
                    "Shared monthly plan for two members."),
            new Seed("Family Membership", "3999", "1 month", 1, "month", 4, "full", null,
                    List.of("Gym floor access", "Group classes", "Locker access", "Family add-on pricing"),
                    "Family plan covering up to four linked members."));

    private final MembershipPlanRepository planRepository;

    public MembershipPlanSeedService(MembershipPlanRepository planRepository) {
        this.planRepository = planRepository;
    }

    /** Seeds starter plans iff the org has none. Returns number created. */
    @Transactional
    public int seedIfEmpty(String orgId) {
        if (planRepository.countByOrganizationId(orgId) > 0) return 0;
        int n = 0;
        for (Seed s : STARTERS) {
            MembershipPlan p = new MembershipPlan();
            p.setId(UUID.randomUUID().toString());
            p.setOrganizationId(orgId);
            p.setName(s.name());
            p.setPrice(new BigDecimal(s.price()));
            p.setCurrency("INR");
            p.setDuration(s.duration());
            p.setDurationValue(s.durationValue());
            p.setDurationUnit(s.durationUnit());
            p.setMemberCapacity(s.capacity());
            p.setAccessType(s.accessType());
            p.setVisitLimit(s.visitLimit());
            p.setDescription(s.description());
            p.setBenefits(toJsonArray(s.benefits()));
            p.setFeatures(p.getBenefits());
            p.setStatus("active");
            p.setBillingType("one_time");
            p.setCreatedAt(Instant.now());
            p.setUpdatedAt(Instant.now());
            planRepository.save(p);
            n++;
        }
        return n;
    }

    private static String toJsonArray(List<String> items) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < items.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append('"').append(items.get(i).replace("\"", "\\\"")).append('"');
        }
        return sb.append(']').toString();
    }
}
