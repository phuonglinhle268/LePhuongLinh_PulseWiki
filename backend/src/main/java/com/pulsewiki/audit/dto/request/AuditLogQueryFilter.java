package com.pulsewiki.audit.dto.request;

import java.time.Instant;
import java.util.UUID;

/**
 * Bộ tham số lọc & phân trang khi tra cứu Nhật ký Kiểm toán (GET /api/v1/audit-logs — UC-21).
 *
 * @param action loại hành động (VD: LOGIN, LOGIN_LOCKED, CREATE_DEPARTMENT, DEACTIVATE_USER)
 * @param actorId lọc theo người thực hiện thao tác
 * @param targetType loại đối tượng bị tác động (VD: USER, DEPARTMENT, ORGANIZATION, DOCUMENT)
 * @param targetId lọc theo ID đối tượng cụ thể
 * @param from thời điểm bắt đầu (ISO-8601 UTC, bao gồm)
 * @param to thời điểm kết thúc (ISO-8601 UTC, bao gồm)
 * @param page trang hiện tại (bắt đầu từ 0)
 * @param size số bản ghi mỗi trang (1..100, mặc định 20)
 */
public record AuditLogQueryFilter(
        String action,
        UUID actorId,
        String targetType,
        UUID targetId,
        Instant from,
        Instant to,
        Integer page,
        Integer size
) {
}
