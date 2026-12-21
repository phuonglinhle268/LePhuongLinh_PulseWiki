package com.pulsewiki.quality.dto.response;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Số liệu Health Dashboard thời gian thực (`GET /api/v1/dashboard/health`, UC-19 / KAN-44).
 */
public record HealthDashboardResponse(
        long totalActiveDocuments,
        long verifiedDocuments,
        double verifiedPercentage,
        long pendingProposalsCount,
        long needsReviewCount,
        long conflictCount,
        long openKnowledgeGapsCount,
        List<FailedIndexDocumentItem> failedIndexDocuments
) {
    public record FailedIndexDocumentItem(
            UUID id,
            String title,
            String indexStatus,
            Instant updatedAt
    ) {
    }
}
