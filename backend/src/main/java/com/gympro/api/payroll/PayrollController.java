package com.gympro.api.payroll;

import com.gympro.api.auth.OrgContextService;
import com.gympro.api.model.OrganizationMembership;
import com.gympro.api.model.PayrollEntry;
import com.gympro.api.model.SystemLog;
import com.gympro.api.model.Trainer;
import com.gympro.api.repository.OrganizationMembershipRepository;
import com.gympro.api.repository.PayrollEntryRepository;
import com.gympro.api.repository.SystemLogRepository;
import com.gympro.api.repository.TrainerRepository;
import com.gympro.api.repository.UserRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@RestController
@RequestMapping("/api/payroll")
public class PayrollController {

    private static final Set<String> STAFF_ROLES =
            Set.of("org_owner", "org_admin", "branch_manager", "staff");

    private final PayrollEntryRepository payrollRepository;
    private final OrganizationMembershipRepository membershipRepository;
    private final TrainerRepository trainerRepository;
    private final UserRepository userRepository;
    private final SystemLogRepository logRepo;
    private final OrgContextService orgContext;

    public PayrollController(PayrollEntryRepository payrollRepository,
                             OrganizationMembershipRepository membershipRepository,
                             TrainerRepository trainerRepository,
                             UserRepository userRepository,
                             SystemLogRepository logRepo,
                             OrgContextService orgContext) {
        this.payrollRepository = payrollRepository;
        this.membershipRepository = membershipRepository;
        this.trainerRepository = trainerRepository;
        this.userRepository = userRepository;
        this.logRepo = logRepo;
        this.orgContext = orgContext;
    }

    @GetMapping
    public List<PayrollEntry> list(@RequestHeader("X-Org-Id") String orgId) {
        OrganizationMembership m = orgContext.requireFinance(orgId);
        String branch = orgContext.readBranchScope(m);
        return branch != null
                ? payrollRepository.findByOrganizationIdAndBranchId(orgId, branch)
                : payrollRepository.findByOrganizationId(orgId);
    }

    /**
     * Create a draft payroll entry. employee_id must reference a real staff
     * membership (user id) or trainer in this org — names are resolved
     * server-side and never trusted from the client. The unique
     * (employee_id, period_start, period_end) constraint makes
     * double-processing impossible at the DB level.
     */
    @PostMapping
    @Transactional
    public PayrollEntry create(@RequestHeader("X-Org-Id") String orgId, @RequestBody Map<String, Object> body) {
        OrganizationMembership m = orgContext.requireRole(orgId, "org_owner", "org_admin");
        LocalDate start = date(body, "period_start");
        LocalDate end = date(body, "period_end");
        String employeeId = str(body, "employee_id");
        String employeeType = strOr(body, "employee_type", "staff");
        if (start == null || end == null || employeeId == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "employee_id, period_start, period_end required");
        }
        if (end.isBefore(start)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "period_end before period_start");
        }

        EmployeeRef ref = resolveEmployee(orgId, employeeId, employeeType);

        if (payrollRepository.findByEmployeeIdAndPeriodStartAndPeriodEnd(employeeId, start, end).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Payroll already exists for this period");
        }

        PayrollEntry e = buildEntry(orgId, m, body, employeeId, employeeType, ref, start, end);
        e.setStatus("draft");
        e.setCreatedAt(Instant.now());
        try {
            PayrollEntry saved = payrollRepository.save(e);
            audit(orgId, "PAYROLL_CREATED", "Payroll draft for " + ref.name() + " " + start + ".." + end);
            return saved;
        } catch (DataIntegrityViolationException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Payroll already exists for this period");
        }
    }

    /** Edit a draft entry — recomputes net pay server-side. */
    @PatchMapping("/{id}")
    @Transactional
    public PayrollEntry update(@RequestHeader("X-Org-Id") String orgId,
                               @PathVariable String id,
                               @RequestBody Map<String, Object> body) {
        OrganizationMembership m = orgContext.requireRole(orgId, "org_owner", "org_admin");
        PayrollEntry e = findScoped(orgId, m, id);
        if (!"draft".equals(e.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Only draft payroll entries can be edited");
        }
        PayrollEntry updated = buildEntry(orgId, m, body, e.getEmployeeId(), e.getEmployeeType(),
                new EmployeeRef(e.getEmployeeName(), e.getBranchId()),
                date(body, "period_start") != null ? date(body, "period_start") : e.getPeriodStart(),
                date(body, "period_end") != null ? date(body, "period_end") : e.getPeriodEnd());
        updated.setId(e.getId());
        updated.setOrganizationId(e.getOrganizationId());
        updated.setEmployeeId(e.getEmployeeId());
        updated.setEmployeeName(e.getEmployeeName());
        updated.setEmployeeType(e.getEmployeeType());
        updated.setStatus("draft");
        updated.setCreatedAt(e.getCreatedAt());
        PayrollEntry saved = payrollRepository.save(updated);
        audit(orgId, "PAYROLL_UPDATED", "Payroll draft " + id + " updated");
        return saved;
    }

    /**
     * Transition draft -> processed -> paid. The pay action records payment
     * method + transaction reference and stamps paid_at/paid_by once.
     */
    @PatchMapping("/{id}/status")
    @Transactional
    public PayrollEntry setStatus(@RequestHeader("X-Org-Id") String orgId,
                                  @PathVariable String id,
                                  @RequestBody Map<String, Object> body) {
        OrganizationMembership m = orgContext.requireRole(orgId, "org_owner", "org_admin");
        PayrollEntry e = findScoped(orgId, m, id);
        if ("paid".equals(e.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Payroll already paid");
        }
        if ("cancelled".equals(e.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Payroll entry cancelled");
        }
        String status = str(body, "status");
        if (!List.of("processed", "paid", "cancelled").contains(status)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "invalid status");
        }
        if ("paid".equals(status) && e.getNetPay() != null && e.getNetPay().signum() < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Net pay is negative — fix deductions before paying");
        }
        e.setStatus(status);
        if ("processed".equals(status)) e.setProcessedAt(Instant.now());
        if ("paid".equals(status)) {
            e.setPaidAt(Instant.now());
            e.setPaidBy(orgContext.principal().uid());
            String method = str(body, "payment_method");
            String ref = str(body, "transaction_reference");
            if (method != null) e.setPaymentMethod(method);
            if (ref != null) e.setTransactionReference(ref);
            audit(orgId, "PAYROLL_PAID",
                    "Payroll " + id + " paid net=" + e.getNetPay()
                            + (e.getPaymentMethod() != null ? " via " + e.getPaymentMethod() : ""));
        }
        if ("cancelled".equals(status)) {
            audit(orgId, "PAYROLL_CANCELLED", "Payroll " + id + " cancelled");
        }
        return payrollRepository.save(e);
    }

    /** Payslip view — structured data for the print-friendly frontend slip. */
    @GetMapping("/{id}/payslip")
    public Map<String, Object> payslip(@RequestHeader("X-Org-Id") String orgId, @PathVariable String id) {
        OrganizationMembership m = orgContext.requireFinance(orgId);
        PayrollEntry e = findScoped(orgId, m, id);
        Map<String, Object> out = new java.util.LinkedHashMap<>();
        out.put("id", e.getId());
        out.put("employee_id", e.getEmployeeId());
        out.put("employee_name", e.getEmployeeName());
        out.put("employee_type", e.getEmployeeType());
        out.put("period_start", e.getPeriodStart());
        out.put("period_end", e.getPeriodEnd());
        out.put("base_salary", e.getBaseSalary());
        out.put("commission", e.getCommission());
        out.put("bonuses", e.getBonuses());
        out.put("allowances", e.getAllowances());
        out.put("overtime", e.getOvertime());
        out.put("deductions", e.getDeductions());
        out.put("advance_adjustments", e.getAdvanceAdjustments());
        out.put("net_pay", e.getNetPay());
        out.put("status", e.getStatus());
        out.put("payment_method", e.getPaymentMethod());
        out.put("transaction_reference", e.getTransactionReference());
        out.put("paid_at", e.getPaidAt());
        out.put("notes", e.getNotes());
        return out;
    }

    // ------------------------------------------------------------------

    private record EmployeeRef(String name, String branchId) {}

    /**
     * Resolve employee_id to a real staff member or trainer in this org.
     * Staff are identified by user id; trainers by trainer id or linked user id.
     */
    private EmployeeRef resolveEmployee(String orgId, String employeeId, String employeeType) {
        if ("trainer".equals(employeeType)) {
            return trainerRepository.findByOrganizationId(orgId).stream()
                    .filter(t -> employeeId.equals(t.getId())
                            || employeeId.equals(t.getUserId()))
                    .findFirst()
                    .map(t -> new EmployeeRef(t.getName(), t.getBranchId()))
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST,
                            "Unknown trainer for this organization"));
        }
        boolean isStaff = membershipRepository.findByOrganizationId(orgId).stream()
                .anyMatch(m -> employeeId.equals(m.getUserId())
                        && "active".equals(m.getStatus())
                        && STAFF_ROLES.contains(m.getRole()));
        if (!isStaff) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Unknown staff member for this organization");
        }
        String name = userRepository.findById(employeeId)
                .map(u -> u.getUsername() != null ? u.getUsername() : u.getEmail())
                .orElse(employeeId);
        String branch = membershipRepository.findByOrganizationId(orgId).stream()
                .filter(m -> employeeId.equals(m.getUserId()))
                .map(OrganizationMembership::getBranchId)
                .filter(java.util.Objects::nonNull)
                .findFirst().orElse(null);
        return new EmployeeRef(name, branch);
    }

    private PayrollEntry buildEntry(String orgId, OrganizationMembership m,
                                    Map<String, Object> body, String employeeId,
                                    String employeeType, EmployeeRef ref,
                                    LocalDate start, LocalDate end) {
        PayrollEntry e = new PayrollEntry();
        e.setId(UUID.randomUUID().toString());
        e.setOrganizationId(orgId);
        e.setBranchId(orgContext.resolveBranchId(orgId, m, body.get("branch_id")));
        e.setEmployeeId(employeeId);
        e.setEmployeeName(ref.name());
        e.setEmployeeType(employeeType);
        e.setPeriodStart(start);
        e.setPeriodEnd(end);
        e.setBaseSalary(nonNeg(dec(body, "base_salary")));
        e.setCommission(nonNeg(dec(body, "commission")));
        e.setBonuses(nonNeg(dec(body, "bonuses")));
        e.setAllowances(nonNeg(dec(body, "allowances")));
        e.setOvertime(nonNeg(dec(body, "overtime")));
        e.setDeductions(nonNeg(dec(body, "deductions")));
        e.setAdvanceAdjustments(nonNeg(dec(body, "advance_adjustments")));
        e.setNotes(str(body, "notes"));
        // Net = Basic + Commission + Bonus + Allowances + Overtime
        //       - Deductions - Advance recoveries
        e.setNetPay(e.getBaseSalary()
                .add(e.getCommission()).add(e.getBonuses())
                .add(e.getAllowances()).add(e.getOvertime())
                .subtract(e.getDeductions()).subtract(e.getAdvanceAdjustments()));
        return e;
    }

    private PayrollEntry findScoped(String orgId, OrganizationMembership m, String id) {
        return payrollRepository.findById(id)
                .filter(x -> x.getOrganizationId().equals(orgId))
                .filter(x -> orgContext.canSeeBranch(m, x.getBranchId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private void audit(String orgId, String action, String detail) {
        SystemLog log = new SystemLog();
        log.setId(UUID.randomUUID().toString());
        log.setOrgId(orgId);
        log.setLevel("info");
        log.setAction(action);
        log.setMessage(detail);
        log.setUserId(orgContext.principal().uid());
        log.setCreatedAt(Instant.now());
        logRepo.save(log);
    }

    private static BigDecimal nonNeg(BigDecimal v) {
        if (v == null) return BigDecimal.ZERO;
        if (v.signum() < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "amounts cannot be negative");
        }
        return v;
    }

    private static String str(Map<String, Object> b, String k) {
        Object v = b.get(k);
        return v != null ? v.toString() : null;
    }

    private static String strOr(Map<String, Object> b, String k, String def) {
        String v = str(b, k);
        return v != null && !v.isBlank() ? v : def;
    }

    private static LocalDate date(Map<String, Object> b, String k) {
        String v = str(b, k);
        if (v == null || v.isBlank()) return null;
        try {
            return LocalDate.parse(v);
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "invalid date for " + k);
        }
    }

    private static BigDecimal dec(Map<String, Object> b, String k) {
        String v = str(b, k);
        if (v == null || v.isBlank()) return BigDecimal.ZERO;
        try {
            return new BigDecimal(v);
        } catch (NumberFormatException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "invalid number for " + k);
        }
    }
}
