package com.pulsewiki.quality.dto.response;

import com.pulsewiki.quality.model.enums.ProposalStatus;
import com.pulsewiki.quality.model.enums.ProposalType;

import java.util.UUID;

/**
 * Tóm tắt một {@code Change Proposal} được sinh ra hoặc cập nhật sau khi quét mâu thuẫn (`KAN-42`).
 */
public record DetectedProposalSummary(
        UUID proposalId,
        UUID documentId,
        String documentTitle,
        ProposalType proposalType,
        ProposalStatus status,
        String reason,
        boolean updatedExisting
) {
}
