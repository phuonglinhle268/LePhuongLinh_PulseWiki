package com.pulsewiki.document.dto.response;

import java.util.List;
import java.util.UUID;

/**
 * Phản hồi so sánh 2 phiên bản tài liệu (`GET /api/v1/documents/{id}/compare`, UC-15 / KAN-40):
 * luôn kèm {@code lineDiffs} tính cục bộ và phần giải thích ngữ nghĩa {@code semanticSummary} nếu khả dụng.
 */
public record DocumentCompareResponse(
        UUID documentId,
        UUID fromVersionId,
        String fromVersionLabel,
        UUID toVersionId,
        String toVersionLabel,
        int addedLines,
        int removedLines,
        List<DiffLineItem> lineDiffs,
        String semanticSummary,
        String semanticDiffNote
) {
}
