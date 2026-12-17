package com.pulsewiki.document.dto.response;

import com.pulsewiki.document.model.enums.DocumentStatus;
import com.pulsewiki.document.model.enums.FlagType;

import java.time.Instant;
import java.util.UUID;

/**
 * Kết quả trả về sau khi gắn cờ báo lỗi / cần rà soát cho tài liệu (KAN-26).
 */
public record FlagDocumentResponse(
        UUID documentId,
        DocumentStatus status,
        FlagType flagType,
        String reason,
        UUID flaggedBy,
        Instant flaggedAt
) {
}
