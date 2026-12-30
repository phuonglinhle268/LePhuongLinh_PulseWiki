package com.pulsewiki.auth.dto.request;

import com.pulsewiki.auth.model.enums.Role;
import com.pulsewiki.auth.model.enums.UserStatus;
import jakarta.validation.constraints.NotNull;

import java.util.List;
import java.util.UUID;

public record UpdateUserRequest(
        Role role,
        List<@NotNull(message = "ID phòng ban không được để trống") UUID> departmentIds,
        UserStatus status,
        UUID reassignOwnerId,
        UUID handoverToUserId
) {
    public UpdateUserRequest(
            Role role,
            List<UUID> departmentIds,
            UserStatus status,
            UUID reassignOwnerId
    ) {
        this(role, departmentIds, status, reassignOwnerId, null);
    }

    public UUID resolvedHandoverUserId() {
        return handoverToUserId != null ? handoverToUserId : reassignOwnerId;
    }
}
