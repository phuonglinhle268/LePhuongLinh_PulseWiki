package com.pulsewiki.quality.dto.response;

import java.time.Instant;
import java.util.UUID;

/**
 * Thông báo hệ thống của người dùng (`GET /api/v1/notifications`, KAN-44).
 */
public record NotificationItemResponse(
        UUID id,
        String type,
        String title,
        UUID targetId,
        boolean isRead,
        Instant createdAt
) {
}
