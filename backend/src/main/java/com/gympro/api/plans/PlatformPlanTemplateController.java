package com.gympro.api.plans;

import com.gympro.api.auth.OrgContextService;
import com.gympro.api.model.MembershipPlanTemplate;
import com.gympro.api.model.User;
import com.gympro.api.repository.MembershipPlanTemplateRepository;
import com.gympro.api.repository.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * GymPro platform-admin management of the global membership template
 * catalogue. Templates are shared read-only references for organizations;
 * only platform admins may create/edit them.
 */
@RestController
@RequestMapping("/api/platform/membership-plan-templates")
public class PlatformPlanTemplateController {

    private static final List<String> UNITS = List.of("day", "week", "month", "year");
    private static final List<String> ACCESS = List.of("full", "restricted", "off_peak");

    private final MembershipPlanTemplateRepository templateRepo;
    private final UserRepository userRepository;
    private final OrgContextService orgContext;

    public PlatformPlanTemplateController(MembershipPlanTemplateRepository templateRepo,
                                          UserRepository userRepository,
                                          OrgContextService orgContext) {
        this.templateRepo = templateRepo;
        this.userRepository = userRepository;
        this.orgContext = orgContext;
    }

    private void requirePlatformAdmin() {
        var p = orgContext.principal();
        boolean admin = userRepository.findById(p.uid())
                .map(User::isPlatformAdmin).orElse(false);
        if (!admin) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "platform admin required");
        }
    }

    @GetMapping
    public List<MembershipPlanTemplate> list() {
        requirePlatformAdmin();
        return templateRepo.findAll();
    }

    @PostMapping
    public MembershipPlanTemplate create(@RequestBody Map<String, Object> body) {
        requirePlatformAdmin();
        MembershipPlanTemplate t = new MembershipPlanTemplate();
        apply(t, body, true);
        t.setId(UUID.randomUUID().toString());
        t.setVersion(1);
        t.setStatus(strOr(body, "status", "active"));
        t.setCreatedAt(Instant.now());
        t.setUpdatedAt(Instant.now());
        validate(t);
        return templateRepo.save(t);
    }

    @PutMapping("/{id}")
    public MembershipPlanTemplate update(@PathVariable String id, @RequestBody Map<String, Object> body) {
        requirePlatformAdmin();
        MembershipPlanTemplate t = templateRepo.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        apply(t, body, false);
        if (body.containsKey("status")) t.setStatus(str(body, "status"));
        if (body.containsKey("reference_price")) { /* handled in apply */ }
        // Bump version on catalogue-visible changes so imports record provenance.
        t.setVersion(t.getVersion() == null ? 2 : t.getVersion() + 1);
        t.setUpdatedAt(Instant.now());
        validate(t);
        return templateRepo.save(t);
    }

    private void apply(MembershipPlanTemplate t, Map<String, Object> body, boolean creating) {
        if (creating || body.containsKey("code")) t.setCode(str(body, "code"));
        if (creating || body.containsKey("name")) t.setName(str(body, "name"));
        if (body.containsKey("short_description")) t.setShortDescription(str(body, "short_description"));
        if (body.containsKey("description")) t.setDescription(str(body, "description"));
        if (body.containsKey("benefits")) t.setBenefits(str(body, "benefits"));
        if (creating || body.containsKey("reference_price")) t.setReferencePrice(decimal(body, "reference_price"));
        if (creating || body.containsKey("currency")) t.setCurrency(strOr(body, "currency", "INR"));
        if (body.containsKey("duration_value")) t.setDurationValue(intVal(body, "duration_value"));
        if (body.containsKey("duration_unit")) {
            String u = str(body, "duration_unit");
            if (u != null && !UNITS.contains(u)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "invalid duration_unit");
            }
            t.setDurationUnit(u);
        }
        if (body.containsKey("member_capacity")) t.setMemberCapacity(intVal(body, "member_capacity"));
        if (body.containsKey("access_type")) {
            String a = str(body, "access_type");
            if (a != null && !ACCESS.contains(a)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "invalid access_type");
            }
            t.setAccessType(a);
        }
        if (body.containsKey("visit_limit")) t.setVisitLimit(intVal(body, "visit_limit"));
    }

    private void validate(MembershipPlanTemplate t) {
        if (t.getCode() == null || t.getCode().isBlank()
                || !t.getCode().matches("^[a-z0-9_]{1,50}$")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "valid code required");
        }
        if (t.getName() == null || t.getName().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "name is required");
        }
        if (t.getReferencePrice() == null || t.getReferencePrice().signum() <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "reference_price must be > 0");
        }
        if (t.getDurationValue() == null || t.getDurationValue() <= 0
                || t.getDurationUnit() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "duration_value/unit required");
        }
        if (t.getMemberCapacity() != null && t.getMemberCapacity() < 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "member_capacity must be >= 1");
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

    private static BigDecimal decimal(Map<String, Object> b, String k) {
        String v = str(b, k);
        if (v == null || v.isBlank()) return null;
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
}
