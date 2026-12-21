package com.pulsewiki.quality.dto.request;

import jakarta.validation.constraints.NotEmpty;

import java.util.List;
import java.util.UUID;

/**
 * Yêu cầu duyệt hàng loạt {@code Change Proposal} (`POST /api/v1/triage/batch-approve`, UC-17B).
 */
public record BatchApproveProposalsRequest(
        @NotEmpty(message = "Danh sách proposalIds không được rỗng.")
        List<UUID> proposalIds,
        String reviewNote
) {
}
