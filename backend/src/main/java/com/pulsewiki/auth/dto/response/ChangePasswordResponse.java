package com.pulsewiki.auth.dto.response;

public record ChangePasswordResponse(
        String message,
        int tokenVersion
) {
}
