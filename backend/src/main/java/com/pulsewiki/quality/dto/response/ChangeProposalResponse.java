package com.pulsewiki.quality.dto.response;

import com.pulsewiki.quality.model.enums.ProposalStatus;
import com.pulsewiki.quality.model.enums.ProposalType;

import java.time.Instant;
import java.util.UUID;

/**
 * Thông tin chi tiết một {@code Change Proposal} trả về cho API quản trị chất lượng tri thức (`KAN-43`).
 */
public record ChangeProposalResponse(
        UUID id,
        UUID documentId,
        String documentTitle,
        UUID baseVersionId,
        UUID sourceDocumentId,
        ProposalType proposalType,
        String reason,
        String diffBefore,
        String diffAfter,
        ProposalStatus status,
        int lockVersion,
        UUID reviewedBy,
        String reviewNote,
        Instant createdAt,
        Instant reviewedAt
) {
}
