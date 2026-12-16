package com.pulsewiki.audit.dto.response;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * DTO đại diện 1 dòng Nhật ký Kiểm toán an toàn trả về cho Quản trị viên / Doc Owner (UC-21).
 * Toàn bộ metadata đã được làm sạch (0 raw PII, 0 mật khẩu, 0 token).
 */
public record AuditLogResponse(
        UUID id,
        UUID orgId,
        UUID actorId,
        String actorEmail,
        String actorFullName,
        String action,
        String targetType,
        UUID targetId,
        Map<String, Object> metadata,
        Instant createdAt
) {
}
