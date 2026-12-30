package com.pulsewiki.auth.dto.response;

import com.pulsewiki.auth.model.enums.Role;
import com.pulsewiki.auth.model.enums.UserStatus;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record UserMemberResponse(
        UUID id,
        UUID orgId,
        String email,
        String fullName,
        Role role,
        UserStatus status,
        List<UUID> departmentIds,
        Instant createdAt,
        long ownedDocumentCount
) {
    public UserMemberResponse(
            UUID id,
            UUID orgId,
            String email,
            String fullName,
            Role role,
            UserStatus status,
            List<UUID> departmentIds,
            Instant createdAt
    ) {
        this(id, orgId, email, fullName, role, status, departmentIds, createdAt, 0L);
    }
}
