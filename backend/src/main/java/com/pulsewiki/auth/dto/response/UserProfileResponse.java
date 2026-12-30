package com.pulsewiki.auth.dto.response;

import com.pulsewiki.auth.model.enums.Role;

import java.util.List;
import java.util.UUID;

public record UserProfileResponse(
        UUID id,
        UUID orgId,
        String email,
        String fullName,
        Role role,
        List<UUID> departmentIds,
        String avatarUrl
) {
    public UserProfileResponse(
            UUID id,
            UUID orgId,
            String email,
            String fullName,
            Role role,
            List<UUID> departmentIds
    ) {
        this(id, orgId, email, fullName, role, departmentIds, null);
    }
}
