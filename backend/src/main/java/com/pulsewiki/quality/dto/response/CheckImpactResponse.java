package com.pulsewiki.quality.dto.response;

import java.util.List;

/**
 * Phản hồi của API {@code POST /api/v1/quality/check-impact} (`UC-16`, `KAN-42`).
 */
public record CheckImpactResponse(
        int scannedDocumentsCount,
        List<DetectedProposalSummary> proposals
) {
}
