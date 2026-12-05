package com.gympro.api.plans;

import com.gympro.api.auth.OrgContextService;
import com.gympro.api.model.MembershipPlan;
import com.gympro.api.model.OrganizationMembership;
import com.gympro.api.repository.MemberRepository;
import com.gympro.api.repository.MemberSubscriptionRepository;
import com.gympro.api.repository.MembershipPlanRepository;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/membership-plans")
public class MembershipPlanController {

    private static final List<String> ACCESS_TYPES = List.of("full", "restricted", "off_peak");
    private static final List<String> DURATION_UNITS = List.of("day", "week", "month", "year");

    private final MembershipPlanRepository planRepository;
    private final MemberRepository memberRepository;
    private final MemberSubscriptionRepository subscriptionRepository;
    private final OrgContextService orgContext;

    public MembershipPlanController(MembershipPlanRepository planRepository,
                                    MemberRepository memberRepository,
                                    MemberSubscriptionRepository subscriptionRepository,
                                    OrgContextService orgContext) {
        this.planRepository = planRepository;
        this.memberRepository = memberRepository;
        this.subscriptionRepository = subscriptionRepository;
        this.orgContext = orgContext;
    }

    @GetMapping
    public List<MembershipPlan> list(@RequestHeader("X-Org-Id") String orgId) {
        orgContext.requirePlanAdmin(orgId);
        return planRepository.findByOrganizationId(orgId);
    }

    /**
     * Customer-facing catalogue: any active org member sees only published
     * (status=active) plans of their own org, with server-computed payable
     * price, discount percentage and savings. Draft/inactive plans are
     * never exposed here.
     */
    @GetMapping("/catalog")
    public List<MembershipPlan> catalog(@RequestHeader("X-Org-Id") String orgId) {
        orgContext.requireMembership(orgId);
        return planRepository.findByOrganizationId(orgId).stream()
                .filter(p -> "active".equals(p.getStatus()))
                .toList();
    }

    @PostMapping
    public MembershipPlan create(@RequestHeader("X-Org-Id") String orgId, @RequestBody Map<String, Object> body) {
        orgContext.requireRole(orgId, "org_owner", "org_admin");
        MembershipPlan p = new MembershipPlan();
        p.setId(UUID.randomUUID().toString());
        p.setOrganizationId(orgId);
        apply(p, body, true);
        p.setCreatedAt(Instant.now());
        p.setUpdatedAt(Instant.now());
        validate(p);
        return planRepository.save(p);
    }

    @PutMapping("/{id}")
    public MembershipPlan update(@RequestHeader("X-Org-Id") String orgId,
                                 @PathVariable String id,
                                 @RequestBody Map<String, Object> body) {
        orgContext.requireRole(orgId, "org_owner", "org_admin");
        MembershipPlan p = planRepository.findById(id)
                .filter(x -> x.getOrganizationId().equals(orgId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        apply(p, body, false);
        p.setUpdatedAt(Instant.now());
        validate(p);
        return planRepository.save(p);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@RequestHeader("X-Org-Id") String orgId, @PathVariable String id) {
        orgContext.requireRole(orgId, "org_owner", "org_admin");
        MembershipPlan p = planRepository.findById(id)
                .filter(x -> x.getOrganizationId().equals(orgId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        // members.plan_id and member_subscriptions.plan_id have FKs — a
        // referenced plan cannot be hard-deleted; deactivate it instead.
        if (memberRepository.existsByPlanId(id) || subscriptionRepository.existsByPlanId(id)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "plan is in use by members or subscriptions — deactivate it instead");
        }
        planRepository.delete(p);
        return ResponseEntity.noContent().build();
    }

    private void apply(MembershipPlan p, Map<String, Object> body, boolean creating) {
        if (creating || body.containsKey("name")) p.setName(str(body, "name"));
        if (creating || body.containsKey("price")) p.setPrice(decimal(body, "price", true));
        if (body.containsKey("discount_price")) p.setDiscountPrice(decimal(body, "discount_price", false));
        if (body.containsKey("offer_title")) p.setOfferTitle(str(body, "offer_title"));
        if (body.containsKey("offer_description")) p.setOfferDescription(str(body, "offer_description"));
        if (body.containsKey("offer_start_at")) p.setOfferStartAt(instant(body, "offer_start_at"));
        if (body.containsKey("offer_end_at")) p.setOfferEndAt(instant(body, "offer_end_at"));
        if (creating || body.containsKey("duration")) p.setDuration(str(body, "duration"));
        if (body.containsKey("duration_value")) p.setDurationValue(intVal(body, "duration_value"));
        if (body.containsKey("duration_unit")) {
            String u = str(body, "duration_unit");
            if (u != null && !u.isBlank() && !DURATION_UNITS.contains(u)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "duration_unit must be one of " + DURATION_UNITS);
            }
            p.setDurationUnit(u);
        }
        if (body.containsKey("features")) p.setFeatures(str(body, "features"));
        if (body.containsKey("benefits")) p.setBenefits(str(body, "benefits"));
        if (body.containsKey("short_description")) p.setShortDescription(str(body, "short_description"));
        if (creating || body.containsKey("description")) p.setDescription(str(body, "description"));
        if (creating || body.containsKey("currency")) p.setCurrency(strOr(body, "currency", "INR"));
        if (creating || body.containsKey("billing_type")) p.setBillingType(strOr(body, "billing_type", "one_time"));
        if (creating || body.containsKey("status")) p.setStatus(strOr(body, "status", "active"));
        if (body.containsKey("is_featured") || body.containsKey("featured")) {
            p.setFeatured(Boolean.TRUE.equals(body.get("is_featured"))
                    || Boolean.TRUE.equals(body.get("featured"))
                    || "true".equalsIgnoreCase(str(body, "is_featured")));
        }
        if (body.containsKey("access_type")) {
            String a = str(body, "access_type");
            if (a != null && !a.isBlank() && !ACCESS_TYPES.contains(a)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "access_type must be one of " + ACCESS_TYPES);
            }
            p.setAccessType(a);
        }
        if (body.containsKey("visit_limit")) p.setVisitLimit(intVal(body, "visit_limit"));
        if (body.containsKey("member_capacity")) p.setMemberCapacity(intVal(body, "member_capacity"));
    }

    private void validate(MembershipPlan p) {
        if (p.getName() == null || p.getName().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "name is required");
        }
        try {
            PlanPricing.validate(p);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }

    private static String str(Map<String, Object> b, String k) {
        Object v = b.get(k);
        return v != null ? v.toString() : null;
    }

    private static String strOr(Map<String, Object> b, String k, String def) {
        String v = str(b, k);
        return v != null && !v.isBlank() ? v : def;
    }

    private static BigDecimal decimal(Map<String, Object> b, String k, boolean required) {
        String v = str(b, k);
        if (v == null || v.isBlank()) {
            if (required) return null;
            return null;
        }
        try {
            return new BigDecimal(v);
        } catch (NumberFormatException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "invalid " + k);
        }
    }

    private static Integer intVal(Map<String, Object> b, String k) {
        String v = str(b, k);
        if (v == null || v.isBlank()) return null;
        try {
            return Integer.valueOf(v);
        } catch (NumberFormatException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "invalid " + k);
        }
    }

    private static Instant instant(Map<String, Object> b, String k) {
        String v = str(b, k);
        if (v == null || v.isBlank()) return null;
        try {
            // Accept ISO instant or ISO local date-time (treated as UTC).
            if (v.length() <= 10) {
                return LocalDateTime.parse(v + "T00:00:00").toInstant(ZoneOffset.UTC);
            }
            return v.endsWith("Z") ? Instant.parse(v)
                    : LocalDateTime.parse(v.replace(" ", "T")).toInstant(ZoneOffset.UTC);
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "invalid " + k);
        }
    }
}
