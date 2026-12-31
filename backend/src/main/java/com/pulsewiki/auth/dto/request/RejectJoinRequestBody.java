package com.pulsewiki.auth.dto.request;

import jakarta.validation.constraints.Size;

/**
 * Payload tùy chọn khi từ chối yêu cầu gia nhập công ty (KAN-170).
 */
public record RejectJoinRequestBody(
        @Size(max = 500, message = "Lý do từ chối tối đa 500 ký tự.")
        String rejectReason
) {
}
