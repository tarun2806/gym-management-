package com.gympro.api.plans;

import com.gympro.api.auth.OrgContextService;
import com.gympro.api.model.MembershipPlan;
import com.gympro.api.model.MembershipPlanTemplate;
import com.gympro.api.model.OrganizationMembership;
import com.gympro.api.repository.MembershipPlanRepository;
import com.gympro.api.repository.MembershipPlanTemplateRepository;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Organization-facing global template library. Templates are read-only
 * references; importing copies all fields into a new org-owned plan with
 * status=draft so the owner reviews pricing before publishing.
 */
@RestController
@RequestMapping("/api/membership-plan-templates")
public class PlanTemplateController {

    private final MembershipPlanTemplateRepository templateRepo;
    private final MembershipPlanRepository planRepo;
    private final OrgContextService orgContext;

    public PlanTemplateController(MembershipPlanTemplateRepository templateRepo,
                                  MembershipPlanRepository planRepo,
                                  OrgContextService orgContext) {
        this.templateRepo = templateRepo;
        this.planRepo = planRepo;
        this.orgContext = orgContext;
    }

    /** Any active org member may browse the catalogue. */
    @GetMapping
    public List<MembershipPlanTemplate> list(@RequestHeader("X-Org-Id") String orgId) {
        orgContext.requireMembership(orgId);
        return templateRepo.findByStatusOrderByNameAsc("active");
    }

    /**
     * Import one template into the caller's org. Creates an independent
     * draft plan recording source_template_id + version. Re-importing the
     * same template is rejected — edit the existing plan instead.
     */
    @PostMapping("/{id}/import")
    @Transactional
    public MembershipPlan importTemplate(@RequestHeader("X-Org-Id") String orgId,
                                         @PathVariable String id) {
        OrganizationMembership caller = orgContext.requireRole(orgId, "org_owner", "org_admin");
        MembershipPlanTemplate t = templateRepo.findById(id)
                .filter(x -> "active".equals(x.getStatus()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "template not found"));
        if (planRepo.existsByOrganizationIdAndSourceTemplateId(orgId, t.getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "this template is already imported — edit the existing plan");
        }
        MembershipPlan p = new MembershipPlan();
        p.setId(UUID.randomUUID().toString());
        p.setOrganizationId(orgId);
        p.setName(t.getName());
        p.setPrice(t.getReferencePrice());
        p.setCurrency(t.getCurrency() != null ? t.getCurrency() : "INR");
        p.setShortDescription(t.getShortDescription());
        p.setDescription(t.getDescription());
        p.setBenefits(t.getBenefits());
        p.setFeatures(t.getBenefits()); // legacy column mirrors benefits
        p.setDuration(t.getDurationValue() + " " + t.getDurationUnit() + (t.getDurationValue() == 1 ? "" : "s"));
        p.setDurationValue(t.getDurationValue());
        p.setDurationUnit(t.getDurationUnit());
        p.setMemberCapacity(t.getMemberCapacity());
        p.setAccessType(t.getAccessType());
        p.setVisitLimit(t.getVisitLimit());
        p.setStatus("draft");
        p.setSourceTemplateId(t.getId());
        p.setSourceTemplateVersion(t.getVersion());
        p.setCreatedAt(Instant.now());
        p.setUpdatedAt(Instant.now());
        return planRepo.save(p);
    }
}
