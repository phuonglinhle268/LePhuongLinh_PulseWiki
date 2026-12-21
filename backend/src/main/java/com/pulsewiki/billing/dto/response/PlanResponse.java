package com.pulsewiki.billing.dto.response;

import java.util.UUID;

/**
 * Thông tin gói cước (`FREE 10GB`, `PRO 500GB`, `BUSINESS 2TB`) trả về từ {@code GET /api/v1/billing/plans} (`KAN-46`).
 */
public record PlanResponse(
        UUID id,
        String code,
        String name,
        int monthlyPrice,
        int yearlyPrice,
        int maxMembers,
        int maxDepartments,
        int maxDocuments,
        int maxStorageGb,
        int monthlyAiQuota
) {
}
