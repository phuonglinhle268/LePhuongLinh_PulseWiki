package com.pulsewiki.billing.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pulsewiki.audit.service.AuditEventService;
import com.pulsewiki.auth.model.entity.OrganizationEntity;
import com.pulsewiki.auth.model.entity.UserEntity;
import com.pulsewiki.auth.model.enums.Role;
import com.pulsewiki.auth.repository.OrganizationRepository;
import com.pulsewiki.auth.repository.UserRepository;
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
import com.pulsewiki.platform.dto.request.CreateEnterpriseRequestBody;
import com.pulsewiki.platform.dto.response.EnterpriseRequestResponse;
import com.pulsewiki.platform.model.entity.EnterpriseRequestEntity;
import com.pulsewiki.platform.model.enums.EnterpriseRequestStatus;
import com.pulsewiki.platform.repository.EnterpriseRequestRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.LinkedHashMap;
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
    private final EnterpriseRequestRepository enterpriseRequestRepository;
    private final OrganizationRepository organizationRepository;
    private final UserRepository userRepository;
    private final ObjectMapper objectMapper;

    public BillingService(
            PlanRepository planRepository,
            SubscriptionRepository subscriptionRepository,
            OrgQuotaService orgQuotaService,
            QuotaGuardService quotaGuardService,
            AuditEventService auditEventService
    ) {
        this(
                planRepository,
                subscriptionRepository,
                orgQuotaService,
                quotaGuardService,
                auditEventService,
                null,
                null,
                null,
                new ObjectMapper()
        );
    }

    @Autowired
    public BillingService(
            PlanRepository planRepository,
            SubscriptionRepository subscriptionRepository,
            OrgQuotaService orgQuotaService,
            QuotaGuardService quotaGuardService,
            AuditEventService auditEventService,
            EnterpriseRequestRepository enterpriseRequestRepository,
            OrganizationRepository organizationRepository,
            UserRepository userRepository,
            ObjectMapper objectMapper
    ) {
        this.planRepository = planRepository;
        this.subscriptionRepository = subscriptionRepository;
        this.orgQuotaService = orgQuotaService;
        this.quotaGuardService = quotaGuardService;
        this.auditEventService = auditEventService;
        this.enterpriseRequestRepository = enterpriseRequestRepository;
        this.organizationRepository = organizationRepository;
        this.userRepository = userRepository;
        this.objectMapper = objectMapper;
    }

    @Transactional(readOnly = true)
    public List<PlanResponse> listPlans() {
        return planRepository.findAll().stream()
                .filter(p -> !"ENTERPRISE".equalsIgnoreCase(p.getCode()))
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
        if ("ENTERPRISE".equals(targetCode)) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "BAD_REQUEST",
                    "Gói ENTERPRISE cần gửi yêu cầu và được Quản trị viên nền tảng phê duyệt."
            );
        }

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

    @Transactional
    public EnterpriseRequestResponse submitEnterpriseRequest(
            UserPrincipal principal,
            CreateEnterpriseRequestBody request
    ) {
        if (principal == null || principal.isSystemAdmin() || principal.orgId() == null
                || principal.role() != Role.COMPANY_ADMIN) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "AUTH_FORBIDDEN",
                    "Chỉ Quản trị viên công ty mới có quyền gửi yêu cầu nâng cấp Enterprise."
            );
        }
        UUID orgId = principal.orgId();
        if (enterpriseRequestRepository.existsByOrgIdAndStatus(orgId, EnterpriseRequestStatus.PENDING)) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "RESOURCE_ALREADY_EXISTS",
                    "Công ty đang có một yêu cầu nâng cấp Enterprise chờ duyệt."
            );
        }

        Map<String, Integer> requestedLimits = new LinkedHashMap<>();
        if (request.maxMembers() != null) requestedLimits.put("maxMembers", request.maxMembers());
        if (request.maxDepartments() != null) requestedLimits.put("maxDepartments", request.maxDepartments());
        if (request.maxDocuments() != null) requestedLimits.put("maxDocuments", request.maxDocuments());
        if (request.maxStorageGb() != null) requestedLimits.put("maxStorageGb", request.maxStorageGb());
        if (request.monthlyAiQuota() != null) requestedLimits.put("monthlyAiQuota", request.monthlyAiQuota());

        EnterpriseRequestEntity entity = new EnterpriseRequestEntity();
        entity.setOrgId(orgId);
        entity.setRequestedBy(principal.userId());
        entity.setContactEmail(trimToNull(request.contactEmail()));
        entity.setNote(trimToNull(request.note()));
        entity.setCustomLimitsJsonb(toJson(requestedLimits));
        entity.setStatus(EnterpriseRequestStatus.PENDING);
        entity = enterpriseRequestRepository.save(entity);

        auditEventService.record(
                orgId,
                principal.userId(),
                "SUBMIT_ENTERPRISE_REQUEST",
                "ENTERPRISE_REQUEST",
                entity.getId(),
                Map.of("status", "PENDING")
        );

        return toEnterpriseResponse(entity);
    }

    @Transactional(readOnly = true)
    public List<EnterpriseRequestResponse> listOrgEnterpriseRequests(UserPrincipal principal) {
        UUID orgId = requireCompanyOrgId(principal);
        return enterpriseRequestRepository.findByOrgIdOrderByCreatedAtDesc(orgId).stream()
                .map(this::toEnterpriseResponse)
                .toList();
    }

    private EnterpriseRequestResponse toEnterpriseResponse(EnterpriseRequestEntity entity) {
        String orgName = organizationRepository == null
                ? "Tổ chức"
                : organizationRepository.findById(entity.getOrgId())
                        .map(OrganizationEntity::getName)
                        .orElse("Tổ chức");
        String requesterName = userRepository == null
                ? "Quản trị viên"
                : userRepository.findById(entity.getRequestedBy())
                        .map(UserEntity::getFullName)
                        .orElse("Quản trị viên");

        return new EnterpriseRequestResponse(
                entity.getId(),
                entity.getOrgId(),
                orgName,
                entity.getRequestedBy(),
                requesterName,
                entity.getContactEmail(),
                entity.getNote(),
                entity.getCustomLimitsJsonb(),
                entity.getStatus(),
                entity.getReviewNote(),
                entity.getReviewedBy(),
                entity.getReviewedAt(),
                entity.getCreatedAt()
        );
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "BAD_REQUEST", "Không thể tuần tự hóa dữ liệu.");
        }
    }

    private static String trimToNull(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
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
