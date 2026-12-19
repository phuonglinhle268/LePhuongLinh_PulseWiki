package com.pulsewiki.rag.dto.response;

import com.pulsewiki.document.model.enums.DocType;
import com.pulsewiki.document.model.enums.DocumentStatus;
import com.pulsewiki.document.model.enums.SecurityLevel;

import java.util.UUID;

/**
 * Kết quả ứng viên chunk trả về từ {@code HybridSearchRepository} (FTS hoặc pgvector) phục vụ gộp RRF (`KAN-35`),
 * Rerank và gắn trích dẫn `[1]..[n]` (`UC-12`).
 */
public record HybridSearchCandidate(
        UUID chunkId,
        UUID documentId,
        UUID versionId,
        int chunkIndex,
        int pageNumber,
        String sectionTitle,
        String content,
        String documentTitle,
        DocType docType,
        DocumentStatus documentStatus,
        SecurityLevel securityLevel,
        String versionLabel,
        double score,
        int rank
) {
}
