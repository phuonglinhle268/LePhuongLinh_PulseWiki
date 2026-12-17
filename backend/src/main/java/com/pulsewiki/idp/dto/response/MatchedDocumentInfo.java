package com.pulsewiki.idp.dto.response;

import com.pulsewiki.document.model.enums.DocumentStatus;

import java.util.UUID;

/**
 * Thông tin tài liệu cũ đã tồn tại trong công ty trùng hoặc tương đồng với tệp đang tải lên (UC-10 / KAN-30).
 */
public record MatchedDocumentInfo(
        UUID documentId,
        String title,
        String currentVersionLabel,
        DocumentStatus status,
        String documentUrl,
        String matchType,
        double similarityScore
) {
}
