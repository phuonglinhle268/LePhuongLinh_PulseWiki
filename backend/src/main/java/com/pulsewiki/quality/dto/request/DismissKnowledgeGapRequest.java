package com.pulsewiki.quality.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Yêu cầu bỏ qua {@code Knowledge Gap} kèm lý do (`POST /api/v1/knowledge-gaps/{id}/dismiss`).
 */
public record DismissKnowledgeGapRequest(
        @NotBlank(message = "Lý do đóng Knowledge Gap không được để trống.")
        @Size(min = 5, max = 500, message = "Lý do phải từ 5 đến 500 ký tự.")
        String reason
) {
}
