package com.pulsewiki.platform.dto.response;

public record PlatformOverviewResponse(
        long totalOrgs,
        long activeOrgs,
        long suspendedOrgs,
        long totalActiveUsers,
        long totalStorageUsedMb,
        long totalAiUsedCount,
        long pendingEnterpriseRequests
) {
}
