package com.pulsewiki.document.dto.response;

import com.pulsewiki.document.model.enums.DocType;
import com.pulsewiki.document.model.enums.DocumentStatus;
import com.pulsewiki.document.model.enums.IndexStatus;
import com.pulsewiki.document.model.enums.SecurityLevel;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Thông tin tóm tắt 1 tài liệu trong danh sách Kho Wiki (KAN-24).
 */
public record DocumentSummaryResponse(
        UUID id,
        UUID orgId,
        UUID departmentId,
        UUID ownerId,
        UUID currentVersionId,
        String versionLabel,
        String title,
        DocType docType,
        DocumentStatus status,
        SecurityLevel securityLevel,
        boolean aiIndexable,
        IndexStatus indexStatus,
        LocalDate effectiveDate,
        LocalDate expiryDate,
        int lockVersion,
        List<String> tags,
        Instant updatedAt
) {
}
