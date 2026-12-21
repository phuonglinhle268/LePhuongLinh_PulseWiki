package com.pulsewiki.quality.dto.request;

import java.util.UUID;

/**
 * Yêu cầu kiểm tra tác động &amp; phát hiện mâu thuẫn (`POST /api/v1/quality/check-impact`, UC-16 / KAN-42):
 * truyền {@code sourceDocumentId} (tài liệu vừa xuất bản có {@code ai_indexable = true})
 * hoặc dán trực tiếp {@code sourceTitle} + {@code sourceText}.
 */
public record CheckImpactRequest(
        UUID sourceDocumentId,
        String sourceTitle,
        String sourceText
) {
}
