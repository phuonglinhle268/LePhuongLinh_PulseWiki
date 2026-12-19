package com.pulsewiki.rag.service;

import com.pulsewiki.rag.dto.response.HybridSearchCandidate;
import com.pulsewiki.rag.dto.response.RrfCandidate;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Dịch vụ gộp kết quả truy xuất song song (FTS + pgvector) bằng thuật toán
 * Reciprocal Rank Fusion (RRF) theo công thức {@code sum(1 / (k + rank))} với {@code k = 60} (KAN-35, UC-12).
 */
@Service
public class RrfFusionService {

    public static final int DEFAULT_K = 60;
    public static final int DEFAULT_TOP_N = 15;

    /**
     * Gộp danh sách ứng viên FTS và Vector bằng RRF với tham số mặc định ({@code k = 60}, {@code topN = 15}).
     */
    public List<RrfCandidate> fuse(
            List<HybridSearchCandidate> ftsCandidates,
            List<HybridSearchCandidate> vectorCandidates
    ) {
        return fuse(ftsCandidates, vectorCandidates, DEFAULT_K, DEFAULT_TOP_N);
    }

    /**
     * Gộp danh sách ứng viên FTS và Vector bằng RRF và giữ lại {@code topN} ứng viên có điểm cao nhất.
     */
    public List<RrfCandidate> fuse(
            List<HybridSearchCandidate> ftsCandidates,
            List<HybridSearchCandidate> vectorCandidates,
            int k,
            int topN
    ) {
        if (topN <= 0) {
            return List.of();
        }
        int effectiveK = Math.max(1, k);
        Map<UUID, MutableRrfAccumulator> merged = new LinkedHashMap<>();

        accumulate(merged, ftsCandidates, effectiveK, true);
        accumulate(merged, vectorCandidates, effectiveK, false);

        if (merged.isEmpty()) {
            return List.of();
        }

        return merged.values().stream()
                .map(MutableRrfAccumulator::toRrfCandidate)
                .sorted(Comparator
                        .comparingDouble(RrfCandidate::rrfScore).reversed()
                        .thenComparing(c -> c.candidate().score(), Comparator.reverseOrder()))
                .limit(topN)
                .toList();
    }

    private void accumulate(
            Map<UUID, MutableRrfAccumulator> merged,
            List<HybridSearchCandidate> list,
            int k,
            boolean isFts
    ) {
        if (list == null || list.isEmpty()) {
            return;
        }
        for (int i = 0; i < list.size(); i++) {
            HybridSearchCandidate item = list.get(i);
            int rank = item.rank() > 0 ? item.rank() : (i + 1);
            double contribution = 1.0d / (k + rank);

            MutableRrfAccumulator acc = merged.computeIfAbsent(
                    item.chunkId(),
                    ignored -> new MutableRrfAccumulator(item)
            );
            acc.addContribution(contribution, rank, isFts);
        }
    }

    private static final class MutableRrfAccumulator {
        private final HybridSearchCandidate candidate;
        private double score;
        private Integer ftsRank;
        private Integer vectorRank;

        private MutableRrfAccumulator(HybridSearchCandidate candidate) {
            this.candidate = candidate;
        }

        private void addContribution(double delta, int rank, boolean isFts) {
            this.score += delta;
            if (isFts) {
                if (this.ftsRank == null || rank < this.ftsRank) {
                    this.ftsRank = rank;
                }
            } else {
                if (this.vectorRank == null || rank < this.vectorRank) {
                    this.vectorRank = rank;
                }
            }
        }

        private RrfCandidate toRrfCandidate() {
            return new RrfCandidate(candidate, score, ftsRank, vectorRank);
        }
    }
}
