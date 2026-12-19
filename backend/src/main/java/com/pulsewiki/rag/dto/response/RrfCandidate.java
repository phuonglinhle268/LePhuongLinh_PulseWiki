package com.pulsewiki.rag.dto.response;

/**
 * Ứng viên chunk sau bước gộp điểm Reciprocal Rank Fusion (RRF, {@code k = 60}) từ FTS và Vector Search (KAN-35).
 */
public record RrfCandidate(
        HybridSearchCandidate candidate,
        double rrfScore,
        Integer ftsRank,
        Integer vectorRank
) {
}
