package com.pulsewiki.rag.service;

import com.pulsewiki.document.model.enums.DocType;
import com.pulsewiki.document.model.enums.DocumentStatus;
import com.pulsewiki.document.model.enums.SecurityLevel;
import com.pulsewiki.rag.dto.response.HybridSearchCandidate;
import com.pulsewiki.rag.dto.response.RrfCandidate;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/**
 * Unit test cho {@link RrfFusionService} (KAN-35):
 * xác minh công thức RRF ({@code k = 60}), cộng dồn điểm khi chunk xuất hiện ở cả FTS & Vector,
 * và giới hạn {@code topN}.
 */
class RrfFusionServiceTest {

    private final RrfFusionService service = new RrfFusionService();

    @Test
    void fuse_shouldCombineFtsAndVectorScoresWithK60() {
        UUID docId = UUID.randomUUID();
        UUID versionId = UUID.randomUUID();
        UUID chunkBoth = UUID.randomUUID();
        UUID chunkFtsOnly = UUID.randomUUID();
        UUID chunkVecOnly = UUID.randomUUID();

        // FTS: chunkFtsOnly (#1), chunkBoth (#2)
        // Vector: chunkVecOnly (#1), chunkBoth (#2)
        // RRF(k=60):
        // - chunkBoth = 1/(60+2) + 1/(60+2) = 2/62 = 0.032258...
        // - chunkFtsOnly = 1/(60+1) = 1/61 = 0.016393...
        // - chunkVecOnly = 1/(60+1) = 1/61 = 0.016393...
        List<HybridSearchCandidate> fts = List.of(
                candidate(chunkFtsOnly, docId, versionId, 0, 0.90, 1),
                candidate(chunkBoth, docId, versionId, 1, 0.70, 2)
        );
        List<HybridSearchCandidate> vec = List.of(
                candidate(chunkVecOnly, docId, versionId, 2, 0.95, 1),
                candidate(chunkBoth, docId, versionId, 1, 0.85, 2)
        );

        List<RrfCandidate> fused = service.fuse(fts, vec, 60, 15);

        assertThat(fused).hasSize(3);
        assertThat(fused.get(0).candidate().chunkId()).isEqualTo(chunkBoth);
        assertThat(fused.get(0).rrfScore()).isCloseTo(2.0d / 62.0d, within(1e-9));
        assertThat(fused.get(0).ftsRank()).isEqualTo(2);
        assertThat(fused.get(0).vectorRank()).isEqualTo(2);

        assertThat(fused.get(1).rrfScore()).isCloseTo(1.0d / 61.0d, within(1e-9));
        assertThat(fused.get(2).rrfScore()).isCloseTo(1.0d / 61.0d, within(1e-9));
    }

    @Test
    void fuse_shouldRespectTopNAndHandleEmptyLists() {
        UUID docId = UUID.randomUUID();
        UUID versionId = UUID.randomUUID();

        List<HybridSearchCandidate> fts = List.of(
                candidate(UUID.randomUUID(), docId, versionId, 0, 0.9, 1),
                candidate(UUID.randomUUID(), docId, versionId, 1, 0.8, 2),
                candidate(UUID.randomUUID(), docId, versionId, 2, 0.7, 3)
        );

        assertThat(service.fuse(fts, List.of(), 60, 2)).hasSize(2);
        assertThat(service.fuse(List.of(), List.of(), 60, 15)).isEmpty();
        assertThat(service.fuse(null, null, 60, 15)).isEmpty();
    }

    private static HybridSearchCandidate candidate(
            UUID chunkId, UUID docId, UUID versionId, int chunkIndex, double score, int rank
    ) {
        return new HybridSearchCandidate(
                chunkId, docId, versionId, chunkIndex, 1, "Mục 1", "Nội dung " + chunkIndex,
                "Tài liệu", DocType.POLICY, DocumentStatus.VERIFIED, SecurityLevel.PUBLIC_ORG,
                "v1.0", score, rank
        );
    }
}
