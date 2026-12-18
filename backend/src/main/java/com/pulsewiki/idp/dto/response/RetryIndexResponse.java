package com.pulsewiki.idp.dto.response;

import com.pulsewiki.document.model.enums.IndexStatus;

import java.util.UUID;

/**
 * Kết quả trả về khi gọi {@code POST /api/v1/documents/{id}/retry-index} (KAN-31).
 */
public record RetryIndexResponse(
        UUID documentId,
        UUID versionId,
        IndexStatus indexStatus,
        int indexedChunks,
        String message
) {
}
