package com.gympro.api.members;

import com.gympro.api.model.Member;
import com.gympro.api.model.MemberSubscription;
import com.gympro.api.model.MembershipPlan;
import com.gympro.api.model.Payment;
import com.gympro.api.plans.PlanPricing;
import com.gympro.api.repository.MemberRepository;
import com.gympro.api.repository.MemberSubscriptionRepository;
import com.gympro.api.repository.MembershipPlanRepository;
import com.gympro.api.repository.PaymentRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Single write-path for the member money/access lifecycle:
 * purchase → payment record → verified funds → subscription snapshot →
 * member access state. All steps run in one transaction so billing,
 * membership and ledger views can never diverge.
 *
 * Prices are always computed server-side via {@link PlanPricing}; client
 * amounts are never trusted.
 */
@Service
public class MemberLifecycleService {

    private final MemberRepository memberRepository;
    private final MemberSubscriptionRepository subscriptionRepository;
    private final MembershipPlanRepository planRepository;
    private final PaymentRepository paymentRepository;

    public MemberLifecycleService(MemberRepository memberRepository,
                                  MemberSubscriptionRepository subscriptionRepository,
                                  MembershipPlanRepository planRepository,
                                  PaymentRepository paymentRepository) {
        this.memberRepository = memberRepository;
        this.subscriptionRepository = subscriptionRepository;
        this.planRepository = planRepository;
        this.paymentRepository = paymentRepository;
    }

    /**
     * Records a membership purchase for a member.
     *
     * @param activateNow true when funds are already verified (cash collected
     *                    by authorized staff); false leaves a pending payment
     *                    that a finance role must verify before activation.
     * @return the saved payment; when activateNow the subscription is linked
     *         on {@link Payment#getMemberSubscriptionId()}.
     */
    @Transactional
    public Payment recordPurchase(String orgId, String actorUserId, Member member,
                                  MembershipPlan plan, String paymentMethod,
                                  String transactionRef, String idempotencyKey,
                                  boolean activateNow, String startFrom) {
        // Idempotent replay: an explicit key returns the original payment.
        if (idempotencyKey != null && !idempotencyKey.isBlank()) {
            var prior = paymentRepository
                    .findByOrganizationIdAndIdempotencyKey(orgId, idempotencyKey);
            if (prior.isPresent()) return prior.get();
        }
        // Duplicate-submission guard: while an equivalent pending payment
        // exists for this member+plan, return it instead of creating another.
        // Only applies to pending (unverified) purchases — completed payments
        // never block a legitimate renewal, upgrade or second transaction.
        if (!activateNow && member.getId() != null && plan.getId() != null) {
            var pending = paymentRepository.findPendingForMemberPlan(
                    orgId, member.getId(), plan.getId());
            if (!pending.isEmpty()) return pending.get(0);
        }
        Instant now = Instant.now();
        BigDecimal payable = PlanPricing.payablePrice(plan, now);

        Payment p = new Payment();
        p.setId(UUID.randomUUID().toString());
        p.setOrganizationId(orgId);
        p.setBranchId(member.getBranchId());
        p.setMemberId(member.getId());
        p.setAmount(payable);
        p.setType("membership");
        p.setStatus(activateNow ? "completed" : "pending");
        p.setPlanId(plan.getId());
        p.setPlanName(plan.getName());
        p.setPaymentMethod(paymentMethod);
        p.setTransactionRef(transactionRef);
        p.setRecordedBy(actorUserId);
        p.setIdempotencyKey(idempotencyKey);
        p.setCreatedAt(now);
        if (activateNow) {
            p.setVerifiedBy(actorUserId);
            p.setVerifiedAt(now);
        }
        paymentRepository.save(p);

        if (activateNow) {
            MemberSubscription sub = activate(member, plan, p.getId(), actorUserId, startFrom);
            p.setMemberSubscriptionId(sub.getId());
            paymentRepository.save(p);
        }
        return p;
    }

    /**
     * Activates (or extends) a member's membership after verified payment.
     * Idempotent per payment: a payment already linked to a subscription
     * returns that subscription unchanged.
     */
    @Transactional
    public MemberSubscription activate(Member member, MembershipPlan plan,
                                       String paymentId, String actorUserId,
                                       String startFrom) {
        if (paymentId != null) {
            var existing = subscriptionRepository
                    .findByOrganizationIdAndMemberIdOrderByCreatedAtDesc(
                            member.getOrganizationId(), member.getId())
                    .stream()
                    .filter(s -> paymentId.equals(s.getPaymentId()))
                    .findFirst();
            if (existing.isPresent()) return existing.get();
        }

        LocalDate today = LocalDate.now();
        boolean samePlan = plan.getId() != null && plan.getId().equals(member.getPlanId());
        boolean extendFromExpiry = "expiry".equals(startFrom)
                && member.getExpiryDate() != null
                && member.getExpiryDate().isAfter(today)
                && samePlan;

        LocalDate start = extendFromExpiry ? member.getExpiryDate().plusDays(1) : today;
        LocalDate end = addDuration(start, plan.getDurationValue(), plan.getDurationUnit())
                .minusDays(1);

        // Close the superseded active subscription. A period that already
        // ended is "expired"; one cut short by a plan change is "cancelled".
        BigDecimal previousPaid = null;
        List<MemberSubscription> history =
                subscriptionRepository.findByMemberIdOrderByCreatedAtDesc(member.getId());
        for (MemberSubscription prev : history) {
            if (!"active".equals(prev.getStatus())) continue;
            if (previousPaid == null) previousPaid = prev.getPrice();
            prev.setStatus(prev.getEndDate() != null && prev.getEndDate().isBefore(start)
                    ? "expired" : "cancelled");
            subscriptionRepository.save(prev);
        }

        MemberSubscription s = new MemberSubscription();
        s.setId(UUID.randomUUID().toString());
        s.setOrganizationId(member.getOrganizationId());
        s.setBranchId(member.getBranchId());
        s.setMemberId(member.getId());
        s.setPlanId(plan.getId());
        s.setPlanName(plan.getName());
        Instant now = Instant.now();
        s.setPrice(PlanPricing.payablePrice(plan, now));
        s.setOriginalPrice(plan.getPrice());
        s.setDiscountAmount(PlanPricing.savings(plan, now));
        if (PlanPricing.offerActive(plan, now)) s.setOfferTitle(plan.getOfferTitle());
        if (plan.getCurrency() != null) s.setCurrency(plan.getCurrency());
        s.setStatus("active");
        s.setKind(classifyKind(member, plan, previousPaid));
        s.setStartDate(start);
        s.setEndDate(end);
        s.setPaymentId(paymentId);
        s.setCreatedBy(actorUserId);
        s.setCreatedAt(now);
        subscriptionRepository.save(s);

        member.setPlanId(plan.getId());
        member.setPlanName(plan.getName());
        member.setStartDate(start);
        member.setExpiryDate(end);
        member.setStatus("Active");
        member.setAccountStatus("ACTIVE");
        member.setSuspensionReason(null);
        member.setSuspendedAt(null);
        member.setSuspendedBy(null);
        memberRepository.save(member);
        return s;
    }

    /** Reversible suspension — never deletes profile, history or payments. */
    @Transactional
    public Member suspend(Member member, String reason, String actorUserId) {
        member.setAccountStatus("SUSPENDED");
        member.setStatus("Suspended");
        member.setSuspensionReason(reason);
        member.setSuspendedAt(Instant.now());
        member.setSuspendedBy(actorUserId);
        return memberRepository.save(member);
    }

    /**
     * Reactivation requires a currently valid membership — a suspended member
     * must first complete a verified purchase/renewal. Login is never disabled,
     * so the restricted billing portal stays reachable.
     */
    @Transactional
    public Member reactivate(Member member) {
        LocalDate today = LocalDate.now();
        boolean valid = member.getExpiryDate() != null && !member.getExpiryDate().isBefore(today);
        if (!valid) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "membership_expired: renew before reactivating");
        }
        member.setAccountStatus("ACTIVE");
        member.setStatus("Active");
        member.setSuspensionReason(null);
        member.setSuspendedAt(null);
        member.setSuspendedBy(null);
        return memberRepository.save(member);
    }

    /** Owner-facing helper: does this member hold a currently valid membership? */
    public boolean hasValidMembership(Member m) {
        return m.getExpiryDate() != null && !m.getExpiryDate().isBefore(LocalDate.now());
    }

    private static String classifyKind(Member member, MembershipPlan plan, BigDecimal previousPaid) {
        if (member.getPlanId() == null || member.getPlanId().isBlank()) return "new";
        if (plan.getId() != null && plan.getId().equals(member.getPlanId())) return "renewal";
        if (previousPaid != null && plan.getPrice() != null) {
            int cmp = plan.getPrice().compareTo(previousPaid);
            if (cmp > 0) return "upgrade";
            if (cmp < 0) return "downgrade";
        }
        return "renewal";
    }

    private static LocalDate addDuration(LocalDate start, Integer value, String unit) {
        int v = value != null && value > 0 ? value : 1;
        if (unit == null) return start.plusMonths(v);
        return switch (unit) {
            case "day" -> start.plusDays(v);
            case "week" -> start.plusWeeks(v);
            case "year" -> start.plusYears(v);
            default -> start.plusMonths(v);
        };
    }
}
