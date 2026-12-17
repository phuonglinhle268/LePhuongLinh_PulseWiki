package com.pulsewiki.document.dto.response;

import com.pulsewiki.audit.dto.response.PiiFlagResponse;
import com.pulsewiki.document.model.enums.DocType;
import com.pulsewiki.document.model.enums.DocumentStatus;
import com.pulsewiki.document.model.enums.IndexStatus;
import com.pulsewiki.document.model.enums.SecurityLevel;
import com.pulsewiki.document.model.enums.VersionStatus;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Chi tiết đầy đủ tài liệu Wiki kèm nội dung phiên bản hiện hành, cờ PII an toàn và quyền chia sẻ (KAN-24).
 */
public record DocumentDetailResponse(
        UUID id,
        UUID orgId,
        UUID departmentId,
        UUID ownerId,
        UUID currentVersionId,
        int versionNumber,
        String versionLabel,
        VersionStatus versionStatus,
        String title,
        String contentMarkdown,
        String contentHash,
        String fileStorageKey,
        DocType docType,
        DocumentStatus status,
        SecurityLevel securityLevel,
        boolean aiIndexable,
        IndexStatus indexStatus,
        LocalDate effectiveDate,
        LocalDate expiryDate,
        int reviewCycleDays,
        Instant verifiedAt,
        Instant nextReviewAt,
        int lockVersion,
        List<String> tags,
        List<PiiFlagResponse> piiFlags,
        List<DocumentAclResponse> aclEntries,
        Instant updatedAt
) {
}
