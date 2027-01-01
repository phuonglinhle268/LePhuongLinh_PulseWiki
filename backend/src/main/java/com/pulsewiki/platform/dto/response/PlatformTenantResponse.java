package com.pulsewiki.platform.dto.response;

import java.time.Instant;
import java.util.UUID;

public record PlatformTenantResponse(
        UUID id,
        String name,
        String slug,
        String workspaceType,
        String status,
        String planCode,
        String planName,
        long activeUserCount,
        int storageUsedMb,
        int aiUsedCount,
        Instant createdAt
) {
}
