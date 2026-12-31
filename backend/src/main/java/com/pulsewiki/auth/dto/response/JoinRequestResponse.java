package com.pulsewiki.auth.dto.response;

import com.pulsewiki.auth.model.enums.JoinRequestStatus;

import java.time.Instant;
import java.util.UUID;

/**
 * Thông tin yêu cầu gia nhập công ty (không bao giờ trả passwordHash, KAN-167).
 */
public record JoinRequestResponse(
        UUID id,
        UUID orgId,
        String orgName,
        String email,
        String fullName,
        String note,
        String rejectReason,
        JoinRequestStatus status,
        UUID reviewedBy,
        Instant reviewedAt,
        Instant createdAt
) {
}
