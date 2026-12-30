package com.pulsewiki.auth.dto.response;

/**
 * Kết quả thu hồi toàn bộ phiên đăng nhập trên các thiết bị khác (KAN-161 / BR-CONS-04).
 */
public record RevokeSessionsResponse(
        String message,
        int tokenVersion
) {
}
