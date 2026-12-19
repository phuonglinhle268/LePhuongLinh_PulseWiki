package com.pulsewiki.rag.dto.response;

import java.util.List;
import java.util.UUID;

/**
 * Phản hồi chuẩn của API hỏi đáp AI {@code POST /api/v1/rag/ask} (`API_CONTRACT.md`, `UC-12`).
 */
public record RagAskResponse(
        String answer,
        List<RagCitationResponse> citations,
        String fallbackMode,
        UUID knowledgeGapId,
        boolean hasSufficientEvidence
) {
}
