package com.pulsewiki.quality.dto.response;

import java.time.Instant;
import java.util.UUID;

/**
 * Bản ghi {@code Knowledge Gap} hiển thị trên bảng quản trị tri thức (`GET /api/v1/knowledge-gaps`, UC-19 / KAN-44).
 */
public record KnowledgeGapItemResponse(
        UUID id,
        UUID departmentId,
        String question,
        int frequency,
        String status,
        UUID resolvedDocumentId,
        String dismissReason,
        Instant createdAt
) {
}
