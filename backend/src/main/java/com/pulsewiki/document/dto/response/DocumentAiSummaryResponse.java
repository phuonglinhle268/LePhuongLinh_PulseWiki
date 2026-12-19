package com.pulsewiki.document.dto.response;

import java.util.UUID;

/**
 * Phản hồi tóm tắt tài liệu bằng AI (`POST /api/v1/documents/{id}/summarize`, UC-14 / KAN-39).
 */
public record DocumentAiSummaryResponse(
        UUID documentId,
        UUID versionId,
        String versionLabel,
        String summary,
        boolean cached
) {
}
