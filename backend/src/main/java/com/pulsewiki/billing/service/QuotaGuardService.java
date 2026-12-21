package com.pulsewiki.billing.service;

import com.pulsewiki.billing.dto.response.BillingUsageResponse;
import com.pulsewiki.billing.dto.response.OrgQuotaLimits;
import com.pulsewiki.common.exception.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.UUID;

/**
 * Dịch vụ kiểm soát hạn mức tập trung theo gói cước ({@code FREE 10GB}, {@code PRO 500GB}, {@code BUSINESS 2TB})
 * và Add-on mở rộng (`KAN-46`, `AT-11`).
 */
@Service
public class QuotaGuardService {

    private static final long MB_PER_GB = 1024L;

    private final OrgQuotaService orgQuotaService;
    private final JdbcTemplate jdbcTemplate;

    public QuotaGuardService(OrgQuotaService orgQuotaService, JdbcTemplate jdbcTemplate) {
        this.orgQuotaService = orgQuotaService;
        this.jdbcTemplate = jdbcTemplate;
    }

    public void checkMemberQuota(UUID orgId) {
        OrgQuotaLimits limits = orgQuotaService.getQuotaLimits(orgId);
        long used = count(
                "SELECT COUNT(*) FROM users WHERE org_id = ? AND status IN ('ACTIVE', 'PENDING_APPROVAL')",
                orgId
        );
        if (used >= limits.maxMembers()) {
            throwQuotaExceeded("MEMBERS", limits.maxMembers(), used,
                    "Tổ chức đã đạt trần số thành viên của gói " + limits.planCode() + ".");
        }
    }

    public void checkDepartmentQuota(UUID orgId) {
        OrgQuotaLimits limits = orgQuotaService.getQuotaLimits(orgId);
        long used = count(
                "SELECT COUNT(*) FROM departments WHERE org_id = ? AND deleted_at IS NULL",
                orgId
        );
        if (used >= limits.maxDepartments()) {
            throwQuotaExceeded("DEPARTMENTS", limits.maxDepartments(), used,
                    "Tổ chức đã đạt trần số phòng ban của gói " + limits.planCode() + ".");
        }
    }

    public void checkDocumentQuota(UUID orgId) {
        OrgQuotaLimits limits = orgQuotaService.getQuotaLimits(orgId);
        long used = count(
                "SELECT COUNT(*) FROM documents WHERE org_id = ? AND deleted_at IS NULL AND status <> 'DELETED'",
                orgId
        );
        if (used >= limits.maxDocuments()) {
            throwQuotaExceeded("DOCUMENTS", limits.maxDocuments(), used,
                    "Tổ chức đã đạt trần số lượng tài liệu của gói " + limits.planCode() + ".");
        }
    }

    public void checkStorageQuota(UUID orgId, long additionalMb) {
        OrgQuotaLimits limits = orgQuotaService.getQuotaLimits(orgId);
        long maxStorageMb = limits.maxStorageGb() * MB_PER_GB;
        long usedMb = count("SELECT COALESCE(storage_used_mb, 0) FROM organizations WHERE id = ?", orgId);
        if (usedMb + Math.max(0L, additionalMb) > maxStorageMb) {
            throwQuotaExceeded("STORAGE_MB", maxStorageMb, usedMb,
                    "Dung lượng lưu trữ đã vượt trần " + limits.maxStorageGb() + " GB của gói " + limits.planCode() + ".");
        }
    }

    public void checkAiQuota(UUID orgId) {
        OrgQuotaLimits limits = orgQuotaService.getQuotaLimits(orgId);
        long used = count("SELECT COALESCE(ai_used_count, 0) FROM organizations WHERE id = ?", orgId);
        if (used >= limits.monthlyAiQuota()) {
            throwQuotaExceeded("AI_QUERY", limits.monthlyAiQuota(), used,
                    "Tổ chức đã hết hạn mức lượt AI trong tháng của gói " + limits.planCode() + ".");
        }
    }

    public BillingUsageResponse getUsageSummary(UUID orgId) {
        OrgQuotaLimits limits = orgQuotaService.getQuotaLimits(orgId);
        long membersUsed = count(
                "SELECT COUNT(*) FROM users WHERE org_id = ? AND status IN ('ACTIVE', 'PENDING_APPROVAL')",
                orgId
        );
        long departmentsUsed = count(
                "SELECT COUNT(*) FROM departments WHERE org_id = ? AND deleted_at IS NULL",
                orgId
        );
        long documentsUsed = count(
                "SELECT COUNT(*) FROM documents WHERE org_id = ? AND deleted_at IS NULL AND status <> 'DELETED'",
                orgId
        );
        long storageUsedMb = count("SELECT COALESCE(storage_used_mb, 0) FROM organizations WHERE id = ?", orgId);
        long aiUsedCount = count("SELECT COALESCE(ai_used_count, 0) FROM organizations WHERE id = ?", orgId);

        return new BillingUsageResponse(
                limits.planCode(),
                membersUsed,
                limits.maxMembers(),
                departmentsUsed,
                limits.maxDepartments(),
                documentsUsed,
                limits.maxDocuments(),
                storageUsedMb,
                limits.maxStorageGb(),
                limits.maxStorageGb() * MB_PER_GB,
                aiUsedCount,
                limits.monthlyAiQuota()
        );
    }

    private long count(String sql, UUID orgId) {
        Long value = jdbcTemplate.queryForObject(sql, Long.class, orgId);
        return value == null ? 0L : value;
    }

    private static void throwQuotaExceeded(String quotaType, long limit, long used, String message) {
        throw new ApiException(
                HttpStatus.TOO_MANY_REQUESTS,
                "QUOTA_EXCEEDED",
                message,
                Map.of("quotaType", quotaType, "limit", limit, "used", used)
        );
    }
}
