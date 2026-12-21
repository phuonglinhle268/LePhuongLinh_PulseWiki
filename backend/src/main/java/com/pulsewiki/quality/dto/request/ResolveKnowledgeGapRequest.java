package com.pulsewiki.quality.dto.request;

import jakarta.validation.constraints.NotNull;

import java.util.UUID;

/**
 * Yêu cầu đóng {@code Knowledge Gap} sau khi đã xuất bản tài liệu giải đáp (`POST /api/v1/knowledge-gaps/{id}/resolve`).
 */
public record ResolveKnowledgeGapRequest(
        @NotNull(message = "Thiếu resolvedDocumentId.")
        UUID resolvedDocumentId
) {
}
