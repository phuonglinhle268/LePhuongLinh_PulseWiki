package com.pulsewiki.rag.dto.response;

/**
 * Ứng viên chunk đã qua chấm điểm liên quan Cohere Rerank và đạt ngưỡng tin cậy (mặc định {@code >= 0.45}) (KAN-35).
 */
public record RerankedCandidate(
        RrfCandidate rrfCandidate,
        double rerankScore
) {
    public HybridSearchCandidate candidate() {
        return rrfCandidate.candidate();
    }
}
