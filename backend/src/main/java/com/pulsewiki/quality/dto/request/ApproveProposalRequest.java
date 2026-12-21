package com.pulsewiki.quality.dto.request;

/**
 * Yêu cầu phê duyệt một {@code Change Proposal} (`POST /api/v1/change-proposals/{id}/approve`, UC-17).
 */
public record ApproveProposalRequest(
        Integer expectedLockVersion,
        String editedContent,
        String reviewNote
) {
}
