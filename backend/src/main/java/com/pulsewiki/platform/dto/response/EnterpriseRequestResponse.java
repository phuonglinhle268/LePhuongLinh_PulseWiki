package com.pulsewiki.platform.dto.response;

import com.pulsewiki.platform.model.enums.EnterpriseRequestStatus;

import java.time.Instant;
import java.util.UUID;

public record EnterpriseRequestResponse(
        UUID id,
        UUID orgId,
        String orgName,
        UUID requestedBy,
        String requesterName,
        String contactEmail,
        String note,
        String customLimitsJsonb,
        EnterpriseRequestStatus status,
        String reviewNote,
        UUID reviewedBy,
        Instant reviewedAt,
        Instant createdAt
) {
}
