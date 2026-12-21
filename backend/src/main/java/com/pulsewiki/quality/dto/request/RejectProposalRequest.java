package com.pulsewiki.quality.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Yêu cầu từ chối một {@code Change Proposal} (`POST /api/v1/change-proposals/{id}/reject`, UC-17):
 * bắt buộc nhập {@code reviewNote} tối thiểu 10 ký tự.
 */
public record RejectProposalRequest(
        @NotBlank(message = "Lý do từ chối không được để trống.")
        @Size(min = 10, max = 1000, message = "Lý do từ chối phải có ít nhất 10 ký tự.")
        String reviewNote,
        Integer expectedLockVersion
) {
}
