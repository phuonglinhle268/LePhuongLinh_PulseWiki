package com.pulsewiki.auth.dto.response;

public record RegisterWorkspaceResponse(
        String accessToken,
        String refreshToken,
        String tokenType,
        long expiresIn,
        UserProfileResponse user,
        WorkspaceSummaryResponse workspace
) {
}
