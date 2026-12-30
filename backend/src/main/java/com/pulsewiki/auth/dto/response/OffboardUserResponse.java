package com.pulsewiki.auth.dto.response;

/**
 * Kết quả vô hiệu hóa nhân sự kèm số lượng tài liệu đã bàn giao hàng loạt (KAN-166).
 */
public record OffboardUserResponse(
        UserMemberResponse user,
        long reassignedDocumentCount,
        String message
) {
}
