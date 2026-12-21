package com.pulsewiki.billing.dto.response;

/**
 * Báo cáo mức sử dụng tài nguyên thực tế so với trần gói cước (`GET /api/v1/billing/usage`, KAN-46).
 */
public record BillingUsageResponse(
        String planCode,
        long membersUsed,
        int maxMembers,
        long departmentsUsed,
        int maxDepartments,
        long documentsUsed,
        int maxDocuments,
        long storageUsedMb,
        int maxStorageGb,
        long maxStorageMb,
        long aiUsedCount,
        int monthlyAiQuota
) {
}
