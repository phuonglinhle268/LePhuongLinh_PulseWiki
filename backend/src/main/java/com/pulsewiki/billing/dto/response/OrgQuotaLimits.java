package com.pulsewiki.billing.dto.response;

public record OrgQuotaLimits(
        String planCode,
        int maxMembers,
        int maxDepartments,
        int maxDocuments,
        int maxStorageGb,
        int monthlyAiQuota
) {
}
