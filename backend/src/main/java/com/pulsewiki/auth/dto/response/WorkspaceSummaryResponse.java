package com.pulsewiki.auth.dto.response;

import com.pulsewiki.auth.model.enums.WorkspaceType;

import java.util.UUID;

public record WorkspaceSummaryResponse(
        UUID id,
        String name,
        String slug,
        WorkspaceType workspaceType,
        String joinCode,
        String planCode,
        UUID defaultDepartmentId,
        String defaultDepartmentName
) {
}
