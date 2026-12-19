package com.pulsewiki.rag.dto.response;

import com.pulsewiki.document.model.enums.DocumentStatus;

import java.util.UUID;

/**
 * Thẻ trích dẫn nguồn {@code [1]..[n]} đi kèm câu trả lời Hybrid RAG (`UC-12`, `KAN-36`).
 */
public record RagCitationResponse(
        int index,
        UUID documentId,
        UUID versionId,
        String title,
        String versionLabel,
        int pageNumber,
        String sectionTitle,
        String snippet,
        DocumentStatus status,
        String statusWarning,
        double score
) {
}
