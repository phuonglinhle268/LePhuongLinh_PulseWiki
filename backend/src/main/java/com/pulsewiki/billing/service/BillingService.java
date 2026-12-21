package com.pulsewiki.billing.service;

import com.pulsewiki.audit.service.AuditEventService;
import com.pulsewiki.auth.model.enums.Role;
import com.pulsewiki.auth.security.UserPrincipal;
import com.pulsewiki.billing.dto.request.UpgradePlanRequest;
import com.pulsewiki.billing.dto.response.BillingSubscriptionResponse;
import com.pulsewiki.billing.dto.response.BillingUsageResponse;
import com.pulsewiki.billing.dto.response.OrgQuotaLimits;
import com.pulsewiki.billing.dto.response.PlanResponse;
import com.pulsewiki.billing.model.entity.PlanEntity;
import com.pulsewiki.billing.model.entity.SubscriptionEntity;
import com.pulsewiki.billing.model.enums.BillingCycle;
import com.pulsewiki.billing.model.enums.SubscriptionStatus;
import com.pulsewiki.billing.repository.PlanRepository;
import com.pulsewiki.billing.repository.SubscriptionRepository;
import com.pulsewiki.common.exception.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Dịch vụ quản lý bảng giá, gói thuê bao và nâng cấp gói mock ({@code FREE / PRO / BUSINESS}) (`KAN-46`, `AT-11`).
 */
@Service
public class BillingService {

    private final PlanRepository planRepository;
    private final SubscriptionRepository subscriptionRepository;
    private final OrgQuotaService orgQuotaService;
    private final QuotaGuardService quotaGuardService;
    private final AuditEventService auditEventService;

    public BillingService(
            PlanRepository planRepository,
            SubscriptionRepository subscriptionRepository,
            OrgQuotaService orgQuotaService,
            QuotaGuardService quotaGuardService,
            AuditEventService auditEventService
    ) {
        this.planRepository = planRepository;
        this.subscriptionRepository = subscriptionRepository;
        this.orgQuotaService = orgQuotaService;
        this.quotaGuardService = quotaGuardService;
        this.auditEventService = auditEventService;
    }

    @Transactional(readOnly = true)
    public List<PlanResponse> listPlans() {
        return planRepository.findAll().stream()
                .sorted(Comparator.comparingInt(PlanEntity::getMonthlyPrice))
                .map(p -> new PlanResponse(
                        p.getId(),
                        p.getCode(),
                        p.getName(),
                        p.getMonthlyPrice(),
                        p.getYearlyPrice(),
                        p.getMaxMembers(),
                        p.getMaxDepartments(),
                        p.getMaxDocuments(),
                        p.getMaxStorageGb(),
                        p.getMonthlyAiQuota()
                ))
                .toList();
    }

    @Transactional(readOnly = true)
    public BillingSubscriptionResponse getSubscription(UserPrincipal principal) {
        UUID orgId = requireCompanyOrgId(principal);
        SubscriptionEntity sub = subscriptionRepository
                .findTopByOrgIdAndStatusOrderByUpdatedAtDesc(orgId, SubscriptionStatus.ACTIVE)
                .orElse(null);
        OrgQuotaLimits limits = orgQuotaService.getQuotaLimits(orgId);
        PlanEntity plan = sub == null ? null : planRepository.findById(sub.getPlanId()).orElse(null);

        return new BillingSubscriptionResponse(
                limits.planCode(),
                plan == null ? limits.planCode() : plan.getName(),
                sub == null ? BillingCycle.MONTHLY : sub.getBillingCycle(),
                sub == null ? SubscriptionStatus.ACTIVE : sub.getStatus(),
                sub == null ? 0 : sub.getExtraSeats(),
                sub == null ? 0 : sub.getExtraStorageGb(),
                sub == null ? 0 : sub.getExtraAiQuota(),
                limits.maxMembers(),
                limits.maxDepartments(),
                limits.maxDocuments(),
                limits.maxStorageGb(),
                limits.monthlyAiQuota(),
                sub == null ? null : sub.getCurrentPeriodEnd()
        );
    }

    @Transactional(readOnly = true)
    public BillingUsageResponse getUsage(UserPrincipal principal) {
        UUID orgId = requireCompanyOrgId(principal);
        return quotaGuardService.getUsageSummary(orgId);
    }

    /**
     * Nâng cấp gói cước / mua Add-on mock (`FREE / PRO / BUSINESS`) — chỉ dành cho {@code COMPANY_ADMIN} (`AT-11`).
     */
    @Transactional
    public BillingSubscriptionResponse upgradeMockPlan(UserPrincipal principal, UpgradePlanRequest request) {
        if (principal == null || principal.isSystemAdmin() || principal.orgId() == null
                || principal.role() != Role.COMPANY_ADMIN) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "AUTH_FORBIDDEN",
                    "Chỉ Company Admin mới có quyền thay đổi gói cước hoặc mua Add-on."
            );
        }
        UUID orgId = principal.orgId();
        String targetCode = request.planCode().trim().toUpperCase(Locale.ROOT);

        PlanEntity targetPlan = planRepository.findByCode(targetCode)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "RESOURCE_NOT_FOUND",
                        "Không tìm thấy gói cước: " + targetCode
                ));

        BillingCycle cycle = request.billingCycle() == null ? BillingCycle.MONTHLY : request.billingCycle();
        Instant now = Instant.now();
        Instant periodEnd = cycle == BillingCycle.YEARLY
                ? now.plus(365, ChronoUnit.DAYS)
                : now.plus(30, ChronoUnit.DAYS);

        SubscriptionEntity subscription = subscriptionRepository
                .findTopByOrgIdAndStatusOrderByUpdatedAtDesc(orgId, SubscriptionStatus.ACTIVE)
                .orElseGet(SubscriptionEntity::new);

        subscription.setOrgId(orgId);
        subscription.setPlanId(targetPlan.getId());
        subscription.setBillingCycle(cycle);
        subscription.setStatus(SubscriptionStatus.ACTIVE);
        subscription.setExtraSeats(request.extraSeats());
        subscription.setExtraStorageGb(request.extraStorageGb());
        subscription.setExtraAiQuota(request.extraAiQuota());
        subscription.setCurrentPeriodStart(now);
        subscription.setCurrentPeriodEnd(periodEnd);
        subscription.setUpdatedAt(now);
        subscriptionRepository.save(subscription);

        auditEventService.record(
                orgId,
                principal.userId(),
                "UPGRADE_PLAN",
                "SUBSCRIPTION",
                subscription.getId(),
                Map.of(
                        "planCode", targetPlan.getCode(),
                        "billingCycle", cycle.name(),
                        "extraSeats", request.extraSeats(),
                        "extraStorageGb", request.extraStorageGb(),
                        "extraAiQuota", request.extraAiQuota()
                )
        );

        return new BillingSubscriptionResponse(
                targetPlan.getCode(),
                targetPlan.getName(),
                cycle,
                SubscriptionStatus.ACTIVE,
                request.extraSeats(),
                request.extraStorageGb(),
                request.extraAiQuota(),
                targetPlan.getMaxMembers() + request.extraSeats(),
                targetPlan.getMaxDepartments(),
                targetPlan.getMaxDocuments(),
                targetPlan.getMaxStorageGb() + request.extraStorageGb(),
                targetPlan.getMonthlyAiQuota() + request.extraAiQuota(),
                periodEnd
        );
    }

    private static UUID requireCompanyOrgId(UserPrincipal principal) {
        if (principal == null || principal.isSystemAdmin() || principal.orgId() == null) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "AUTH_FORBIDDEN",
                    "Quản trị viên nền tảng không có quyền truy cập gói cước của tổ chức."
            );
        }
        return principal.orgId();
    }
}
