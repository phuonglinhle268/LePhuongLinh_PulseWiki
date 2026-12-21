package com.pulsewiki.quality.dto.response;

import java.util.List;
import java.util.UUID;

/**
 * Kết quả duyệt hàng loạt {@code Change Proposal} (`POST /api/v1/triage/batch-approve`, KAN-43).
 */
public record BatchApproveResponse(
        List<UUID> approvedIds,
        List<SkippedProposalItem> skipped
) {
    public record SkippedProposalItem(
            UUID proposalId,
            String errorCode,
            String message
    ) {
    }
}
