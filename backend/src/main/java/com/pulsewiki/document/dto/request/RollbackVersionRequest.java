package com.pulsewiki.document.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/**
 * Yêu cầu khôi phục (Rollback) về một phiên bản lịch sử; sinh phiên bản mới (CURRENT) và giữ nguyên lịch sử cũ.
 */
public record RollbackVersionRequest(
        @NotNull(message = "ID phiên bản cần khôi phục không được để trống")
        UUID targetVersionId,

        @Size(max = 500, message = "Ghi chú khôi phục tối đa 500 ký tự")
        String changeNote
) {
}
