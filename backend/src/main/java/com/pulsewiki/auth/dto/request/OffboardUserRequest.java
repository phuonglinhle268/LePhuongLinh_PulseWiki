package com.pulsewiki.auth.dto.request;

import java.util.UUID;

/**
 * Payload bàn giao tài liệu khi vô hiệu hóa (offboard) nhân sự (POST /api/v1/users/{id}/offboard, KAN-166).
 */
public record OffboardUserRequest(
        UUID handoverToUserId
) {
}
