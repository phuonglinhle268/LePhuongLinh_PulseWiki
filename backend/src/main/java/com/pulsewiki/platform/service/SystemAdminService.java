package com.pulsewiki.platform.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pulsewiki.audit.service.AuditEventService;
import com.pulsewiki.auth.model.entity.OrganizationEntity;
import com.pulsewiki.auth.model.entity.UserEntity;
import com.pulsewiki.auth.model.enums.OrganizationStatus;
import com.pulsewiki.auth.model.enums.UserStatus;
import com.pulsewiki.auth.repository.OrganizationRepository;
import com.pulsewiki.auth.repository.UserRepository;
import com.pulsewiki.auth.security.UserPrincipal;
import com.pulsewiki.billing.dto.response.PlanResponse;
import com.pulsewiki.billing.model.entity.PlanEntity;
import com.pulsewiki.billing.model.entity.SubscriptionEntity;
import com.pulsewiki.billing.model.enums.BillingCycle;
import com.pulsewiki.billing.model.enums.SubscriptionStatus;
import com.pulsewiki.billing.repository.PlanRepository;
import com.pulsewiki.billing.repository.SubscriptionRepository;
import com.pulsewiki.common.exception.ApiException;
import com.pulsewiki.platform.dto.request.ApproveEnterpriseRequestBody;
import com.pulsewiki.platform.dto.request.RejectEnterpriseRequestBody;
import com.pulsewiki.platform.dto.request.UpdatePlanConfigRequest;
import com.pulsewiki.platform.dto.request.UpdateTenantStatusRequest;
import com.pulsewiki.platform.dto.response.EnterpriseRequestResponse;
import com.pulsewiki.platform.dto.response.PlatformOverviewResponse;
import com.pulsewiki.platform.dto.response.PlatformTenantResponse;
import com.pulsewiki.platform.model.entity.EnterpriseRequestEntity;
import com.pulsewiki.platform.model.enums.EnterpriseRequestStatus;
import com.pulsewiki.platform.repository.EnterpriseRequestRepository;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Dịch vụ Quản trị Nền tảng dành riêng cho {@code SYSTEM_ADMIN} (`UC-02`, `KAN-171`).
 *
 * <p>Tuân thủ tuyệt đối `BR-SEC-01`: không bao giờ truy vấn hay trả về nội dung/tiêu đề tài liệu của tenant.
 */
@Service
public class SystemAdminService {

    private static final Set<String> ALLOWED_CUSTOM_LIMIT_KEYS = Set.of(
            "maxMembers",
            "maxDepartments",
            "maxDocuments",
            "maxStorageGb",
            "monthlyAiQuota"
    );

    private final OrganizationRepository organizationRepository;
    private final UserRepository userRepository;
    private final PlanRepository planRepository;
    private final SubscriptionRepository subscriptionRepository;
    private final EnterpriseRequestRepository enterpriseRequestRepository;
    private final AuditEventService auditEventService;
    private final ObjectMapper objectMapper;
    private final JdbcTemplate jdbcTemplate;

    public SystemAdminService(
            OrganizationRepository organizationRepository,
            UserRepository userRepository,
            PlanRepository planRepository,
            SubscriptionRepository subscriptionRepository,
            EnterpriseRequestRepository enterpriseRequestRepository,
            AuditEventService auditEventService,
            ObjectMapper objectMapper,
            JdbcTemplate jdbcTemplate
    ) {
        this.organizationRepository = organizationRepository;
        this.userRepository = userRepository;
        this.planRepository = planRepository;
        this.subscriptionRepository = subscriptionRepository;
        this.enterpriseRequestRepository = enterpriseRequestRepository;
        this.auditEventService = auditEventService;
        this.objectMapper = objectMapper;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional(readOnly = true)
    public PlatformOverviewResponse getOverview(UserPrincipal principal) {
        requireSystemAdmin(principal);
        List<OrganizationEntity> orgs = organizationRepository.findAll();
        long totalOrgs = orgs.size();
        long activeOrgs = orgs.stream().filter(o -> o.getStatus() == OrganizationStatus.ACTIVE).count();
        long suspendedOrgs = totalOrgs - activeOrgs;
        long totalStorageUsedMb = orgs.stream().mapToLong(OrganizationEntity::getStorageUsedMb).sum();
        long totalAiUsedCount = orgs.stream().mapToLong(OrganizationEntity::getAiUsedCount).sum();

        Long activeUsers = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM users WHERE org_id IS NOT NULL AND status = 'ACTIVE'",
                Long.class
        );
        long totalActiveUsers = activeUsers == null ? 0L : activeUsers;
        long pendingEnterprise = enterpriseRequestRepository.countByStatus(EnterpriseRequestStatus.PENDING);

        return new PlatformOverviewResponse(
                totalOrgs,
                activeOrgs,
                suspendedOrgs,
                totalActiveUsers,
                totalStorageUsedMb,
                totalAiUsedCount,
                pendingEnterprise
        );
    }

    @Transactional(readOnly = true)
    public List<PlatformTenantResponse> listTenants(UserPrincipal principal) {
        requireSystemAdmin(principal);
        Map<UUID, PlanEntity> plansById = new LinkedHashMap<>();
        for (PlanEntity p : planRepository.findAll()) {
            plansById.put(p.getId(), p);
        }

        List<OrganizationEntity> orgs = organizationRepository.findAll(Sort.by(Sort.Direction.DESC, "createdAt"));
        return orgs.stream()
                .map(org -> toTenantResponse(org, plansById))
                .toList();
    }

    @Transactional
    public PlatformTenantResponse updateTenantStatus(
            UserPrincipal principal,
            UUID orgId,
            UpdateTenantStatusRequest request
    ) {
        requireSystemAdmin(principal);
        OrganizationEntity org = organizationRepository.findById(orgId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "RESOURCE_NOT_FOUND",
                        "Không tìm thấy tổ chức."
                ));

        if (org.getStatus() != request.status()) {
            org.setStatus(request.status());
            org = organizationRepository.save(org);

            Map<String, Object> metadata = new LinkedHashMap<>();
            metadata.put("status", org.getStatus().name());
            if (request.reason() != null && !request.reason().isBlank()) {
                metadata.put("reason", request.reason().trim());
            }
            auditEventService.record(
                    org.getId(),
                    principal.userId(),
                    "UPDATE_TENANT_STATUS",
                    "ORGANIZATION",
                    org.getId(),
                    metadata
            );
        }

        Map<UUID, PlanEntity> plansById = new LinkedHashMap<>();
        for (PlanEntity p : planRepository.findAll()) {
            plansById.put(p.getId(), p);
        }
        return toTenantResponse(org, plansById);
    }

    @Transactional(readOnly = true)
    public List<PlanResponse> listPlans(UserPrincipal principal) {
        requireSystemAdmin(principal);
        return planRepository.findAll().stream()
                .sorted(Comparator.comparingInt(PlanEntity::getMonthlyPrice))
                .map(this::toPlanResponse)
                .toList();
    }

    @Transactional
    public PlanResponse updatePlan(
            UserPrincipal principal,
            String code,
            UpdatePlanConfigRequest request
    ) {
        requireSystemAdmin(principal);
        String normalizedCode = code.trim().toUpperCase(Locale.ROOT);
        PlanEntity plan = planRepository.findByCode(normalizedCode)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "RESOURCE_NOT_FOUND",
                        "Không tìm thấy gói cước " + normalizedCode + "."
                ));

        plan.setName(request.name().trim());
        plan.setMonthlyPrice(request.monthlyPrice());
        plan.setYearlyPrice(request.yearlyPrice());
        plan.setMaxMembers(request.maxMembers());
        plan.setMaxDepartments(request.maxDepartments());
        plan.setMaxDocuments(request.maxDocuments());
        plan.setMaxStorageGb(request.maxStorageGb());
        plan.setMonthlyAiQuota(request.monthlyAiQuota());
        plan = planRepository.save(plan);

        auditEventService.record(
                null,
                principal.userId(),
                "UPDATE_PLAN_CONFIG",
                "PLAN",
                plan.getId(),
                Map.of(
                        "planCode", plan.getCode(),
                        "maxMembers", plan.getMaxMembers(),
                        "maxStorageGb", plan.getMaxStorageGb(),
                        "monthlyAiQuota", plan.getMonthlyAiQuota()
                )
        );

        return toPlanResponse(plan);
    }

    @Transactional(readOnly = true)
    public List<EnterpriseRequestResponse> listEnterpriseRequests(
            UserPrincipal principal,
            EnterpriseRequestStatus status
    ) {
        requireSystemAdmin(principal);
        List<EnterpriseRequestEntity> rows = status == null
                ? enterpriseRequestRepository.findAllByOrderByCreatedAtDesc()
                : enterpriseRequestRepository.findByStatusOrderByCreatedAtDesc(status);

        return rows.stream().map(this::toEnterpriseResponse).toList();
    }

    @Transactional
    public EnterpriseRequestResponse approveEnterpriseRequest(
            UserPrincipal principal,
            UUID requestId,
            ApproveEnterpriseRequestBody body
    ) {
        requireSystemAdmin(principal);
        EnterpriseRequestEntity entity = enterpriseRequestRepository.findById(requestId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "RESOURCE_NOT_FOUND",
                        "Không tìm thấy yêu cầu nâng cấp Enterprise."
                ));
        if (entity.getStatus() != EnterpriseRequestStatus.PENDING) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "CONFLICT_ERROR",
                    "Yêu cầu này đã được xử lý trước đó."
            );
        }

        PlanEntity enterprisePlan = planRepository.findByCode("ENTERPRISE")
                .orElseThrow(() -> new ApiException(
                        HttpStatus.INTERNAL_SERVER_ERROR,
                        "INTERNAL_ERROR",
                        "Chưa cấu hình gói ENTERPRISE trong hệ thống."
                ));

        Map<String, Integer> sanitizedLimits = sanitizeCustomLimits(body.customLimits());
        String customLimitsJson = toJson(sanitizedLimits);

        UUID orgId = entity.getOrgId();
        SubscriptionEntity sub = subscriptionRepository
                .findTopByOrgIdAndStatusOrderByUpdatedAtDesc(orgId, SubscriptionStatus.ACTIVE)
                .orElseGet(() -> {
                    SubscriptionEntity created = new SubscriptionEntity();
                    created.setOrgId(orgId);
                    created.setStatus(SubscriptionStatus.ACTIVE);
                    created.setBillingCycle(BillingCycle.YEARLY);
                    Instant now = Instant.now();
                    created.setCurrentPeriodStart(now);
                    created.setCurrentPeriodEnd(now.plus(365, ChronoUnit.DAYS));
                    return created;
                });

        Instant now = Instant.now();
        sub.setPlanId(enterprisePlan.getId());
        sub.setCustomLimitsJsonb(customLimitsJson);
        sub.setUpdatedAt(now);
        subscriptionRepository.save(sub);

        entity.setStatus(EnterpriseRequestStatus.APPROVED);
        entity.setCustomLimitsJsonb(customLimitsJson);
        entity.setReviewNote(trimToNull(body.reviewNote()));
        entity.setReviewedBy(principal.userId());
        entity.setReviewedAt(now);
        entity = enterpriseRequestRepository.save(entity);

        auditEventService.record(
                entity.getOrgId(),
                principal.userId(),
                "APPROVE_ENTERPRISE_REQUEST",
                "ENTERPRISE_REQUEST",
                entity.getId(),
                Map.of("customLimits", sanitizedLimits)
        );

        insertNotification(
                entity.getOrgId(),
                entity.getRequestedBy(),
                "ENTERPRISE_APPROVED",
                "Yêu cầu nâng cấp gói Enterprise đã được phê duyệt",
                entity.getId()
        );

        return toEnterpriseResponse(entity);
    }

    @Transactional
    public EnterpriseRequestResponse rejectEnterpriseRequest(
            UserPrincipal principal,
            UUID requestId,
            RejectEnterpriseRequestBody body
    ) {
        requireSystemAdmin(principal);
        EnterpriseRequestEntity entity = enterpriseRequestRepository.findById(requestId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "RESOURCE_NOT_FOUND",
                        "Không tìm thấy yêu cầu nâng cấp Enterprise."
                ));
        if (entity.getStatus() != EnterpriseRequestStatus.PENDING) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "CONFLICT_ERROR",
                    "Yêu cầu này đã được xử lý trước đó."
            );
        }

        entity.setStatus(EnterpriseRequestStatus.REJECTED);
        entity.setReviewNote(body == null ? null : trimToNull(body.reviewNote()));
        entity.setReviewedBy(principal.userId());
        entity.setReviewedAt(Instant.now());
        entity = enterpriseRequestRepository.save(entity);

        auditEventService.record(
                entity.getOrgId(),
                principal.userId(),
                "REJECT_ENTERPRISE_REQUEST",
                "ENTERPRISE_REQUEST",
                entity.getId(),
                Map.of("status", "REJECTED")
        );

        insertNotification(
                entity.getOrgId(),
                entity.getRequestedBy(),
                "ENTERPRISE_REJECTED",
                "Yêu cầu nâng cấp gói Enterprise chưa được phê duyệt",
                entity.getId()
        );

        return toEnterpriseResponse(entity);
    }

    private PlatformTenantResponse toTenantResponse(OrganizationEntity org, Map<UUID, PlanEntity> plansById) {
        SubscriptionEntity sub = subscriptionRepository
                .findTopByOrgIdAndStatusOrderByUpdatedAtDesc(org.getId(), SubscriptionStatus.ACTIVE)
                .orElse(null);
        PlanEntity plan = sub == null ? null : plansById.get(sub.getPlanId());
        long activeUserCount = userRepository.countByOrgIdAndStatus(org.getId(), UserStatus.ACTIVE);
        return new PlatformTenantResponse(
                org.getId(),
                org.getName(),
                org.getSlug(),
                org.getWorkspaceType().name(),
                org.getStatus().name(),
                plan == null ? "FREE" : plan.getCode(),
                plan == null ? "Gói Miễn phí" : plan.getName(),
                activeUserCount,
                org.getStorageUsedMb(),
                org.getAiUsedCount(),
                org.getCreatedAt()
        );
    }

    private EnterpriseRequestResponse toEnterpriseResponse(EnterpriseRequestEntity entity) {
        String orgName = organizationRepository.findById(entity.getOrgId())
                .map(OrganizationEntity::getName)
                .orElse("Tổ chức");
        String requesterName = userRepository.findById(entity.getRequestedBy())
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

    private PlanResponse toPlanResponse(PlanEntity p) {
        return new PlanResponse(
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
        );
    }

    private Map<String, Integer> sanitizeCustomLimits(Map<String, Integer> raw) {
        Map<String, Integer> sanitized = new LinkedHashMap<>();
        if (raw == null) {
            return sanitized;
        }
        for (Map.Entry<String, Integer> entry : raw.entrySet()) {
            if (!ALLOWED_CUSTOM_LIMIT_KEYS.contains(entry.getKey())) {
                throw new ApiException(
                        HttpStatus.BAD_REQUEST,
                        "BAD_REQUEST",
                        "Khóa hạn mức tùy chỉnh không hợp lệ: " + entry.getKey()
                );
            }
            Integer val = entry.getValue();
            if (val == null || val < 0) {
                throw new ApiException(
                        HttpStatus.BAD_REQUEST,
                        "BAD_REQUEST",
                        "Giá trị hạn mức phải >= 0 cho " + entry.getKey()
                );
            }
            sanitized.put(entry.getKey(), val);
        }
        return sanitized;
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "BAD_REQUEST", "Không thể tuần tự hóa customLimits.");
        }
    }

    private void insertNotification(UUID orgId, UUID recipientId, String type, String title, UUID targetId) {
        if (jdbcTemplate == null || orgId == null || recipientId == null) {
            return;
        }
        jdbcTemplate.update(
                """
                INSERT INTO notifications (id, org_id, recipient_id, type, title, target_id, is_read)
                VALUES (gen_random_uuid(), ?, ?, ?, ?, ?, FALSE)
                """,
                orgId,
                recipientId,
                type,
                title,
                targetId
        );
    }

    private void requireSystemAdmin(UserPrincipal principal) {
        if (principal == null || !principal.isSystemAdmin()) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "AUTH_FORBIDDEN",
                    "Chỉ Quản trị viên nền tảng (SYSTEM_ADMIN) mới có quyền truy cập."
            );
        }
    }

    private String trimToNull(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
