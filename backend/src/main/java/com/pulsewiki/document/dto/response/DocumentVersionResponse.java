package com.pulsewiki.document.dto.response;

import com.pulsewiki.audit.dto.response.PiiFlagResponse;
import com.pulsewiki.document.model.enums.VersionStatus;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Thông tin một phiên bản trong lịch sử tài liệu (`CURRENT`, `SUPERSEDED`, `DRAFT`) — KAN-25.
 */
public record DocumentVersionResponse(
        UUID id,
        UUID documentId,
        int versionNumber,
        String versionLabel,
        VersionStatus versionStatus,
        String contentMarkdown,
        String contentHash,
        String fileStorageKey,
        String changeNote,
        List<PiiFlagResponse> piiFlags,
        UUID createdBy,
        Instant createdAt
) {
}
