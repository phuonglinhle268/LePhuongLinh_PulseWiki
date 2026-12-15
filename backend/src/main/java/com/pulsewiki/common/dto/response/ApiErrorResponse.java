package com.pulsewiki.common.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiErrorResponse(
        String timestamp,
        int status,
        String error,
        String message,
        Object details
) {
    public static ApiErrorResponse of(int status, String error, String message, Object details) {
        return new ApiErrorResponse(Instant.now().toString(), status, error, message, details);
    }

    public static ApiErrorResponse of(int status, String error, String message) {
        return of(status, error, message, null);
    }
}
