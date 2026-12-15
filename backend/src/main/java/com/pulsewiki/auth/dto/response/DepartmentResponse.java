package com.pulsewiki.auth.dto.response;

import java.time.Instant;
import java.util.UUID;

public record DepartmentResponse(
        UUID id,
        UUID orgId,
        String name,
        String description,
        Instant createdAt
) {
}
