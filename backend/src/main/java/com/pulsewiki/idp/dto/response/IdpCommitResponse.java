package com.pulsewiki.idp.dto.response;

import com.pulsewiki.audit.dto.response.PiiFlagResponse;
import com.pulsewiki.document.model.enums.DocumentStatus;
import com.pulsewiki.document.model.enums.IndexStatus;
import com.pulsewiki.document.model.enums.VersionStatus;

import java.util.List;
import java.util.UUID;

/**
 * Kết quả trả về sau khi lưu tài liệu và chạy pipeline lập chỉ mục tách transaction TX1/TX2 (KAN-31).
 */
public record IdpCommitResponse(
        UUID documentId,
        UUID versionId,
        int versionNumber,
        String versionLabel,
        DocumentStatus status,
        VersionStatus versionStatus,
        IndexStatus indexStatus,
        int indexedChunks,
        boolean aiIndexable,
        Integer lockVersion,
        List<PiiFlagResponse> piiFlags,
        String message
) {
}
