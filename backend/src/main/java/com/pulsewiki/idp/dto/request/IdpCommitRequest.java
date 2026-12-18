package com.pulsewiki.idp.dto.request;

import com.pulsewiki.document.model.enums.DocType;
import com.pulsewiki.document.model.enums.SecurityLevel;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Yêu cầu xác nhận lưu và lập chỉ mục tài liệu từ Smart Upload IDP (`POST /api/v1/idp/commit`) — KAN-31.
 */
public record IdpCommitRequest(
        @NotBlank(message = "Khóa tệp lưu trữ (storageKey) không được để trống.")
        @Size(max = 255, message = "storageKey không được vượt quá 255 ký tự.")
        String storageKey,

        @NotNull(message = "Hành động lưu (CREATE_NEW hoặc UPDATE_VERSION) không được để trống.")
        IdpCommitAction action,

        UUID targetDocumentId,

        Integer expectedLockVersion,

        @NotNull(message = "Phòng ban (departmentId) không được để trống.")
        UUID departmentId,

        @NotBlank(message = "Tiêu đề tài liệu không được để trống.")
        @Size(max = 255, message = "Tiêu đề không được vượt quá 255 ký tự.")
        String title,

        DocType docType,

        SecurityLevel securityLevel,

        Boolean aiIndexable,

        @NotBlank(message = "Nội dung Markdown không được để trống.")
        String contentMarkdown,

        @Size(max = 1000, message = "Tóm tắt AI không được vượt quá 1000 ký tự.")
        String aiSummary,

        List<String> tags,

        LocalDate effectiveDate,

        LocalDate expiryDate,

        @Min(value = 7, message = "Chu kỳ rà soát tối thiểu 7 ngày.")
        @Max(value = 3650, message = "Chu kỳ rà soát tối đa 3650 ngày.")
        Integer reviewCycleDays,

        @Size(max = 500, message = "Ghi chú thay đổi không được vượt quá 500 ký tự.")
        String changeNote,

        Boolean publish
) {
}
