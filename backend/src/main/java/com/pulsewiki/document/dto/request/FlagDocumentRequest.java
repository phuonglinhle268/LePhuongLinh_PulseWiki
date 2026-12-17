package com.pulsewiki.document.dto.request;

import com.pulsewiki.document.model.enums.FlagType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Yêu cầu gắn cờ báo lỗi hoặc thông tin lỗi thời trên tài liệu Wiki (KAN-26).
 */
public record FlagDocumentRequest(
        FlagType flagType,

        @NotBlank(message = "Lý do báo lỗi không được để trống")
        @Size(max = 500, message = "Lý do báo lỗi tối đa 500 ký tự")
        String reason
) {
}
