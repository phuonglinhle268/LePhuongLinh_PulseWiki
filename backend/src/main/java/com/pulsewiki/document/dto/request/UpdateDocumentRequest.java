package com.pulsewiki.document.dto.request;

import com.pulsewiki.document.model.enums.DocType;
import com.pulsewiki.document.model.enums.SecurityLevel;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.List;

/**
 * Yêu cầu cập nhật tài liệu Wiki kèm bắt buộc {@code lockVersion} để chống ghi đè đồng thời (BR-CONS-02).
 */
public record UpdateDocumentRequest(
        @NotNull(message = "Thiếu lockVersion để kiểm soát xung đột ghi đè")
        Integer lockVersion,

        @NotBlank(message = "Tiêu đề tài liệu không được để trống")
        @Size(max = 255, message = "Tiêu đề tài liệu tối đa 255 ký tự")
        String title,

        @NotBlank(message = "Nội dung tài liệu không được để trống")
        String contentMarkdown,

        @NotNull(message = "Loại tài liệu không được để trống")
        DocType docType,

        @NotNull(message = "Mức độ bảo mật không được để trống")
        SecurityLevel securityLevel,

        Boolean aiIndexable,

        LocalDate effectiveDate,

        LocalDate expiryDate,

        @Min(value = 7, message = "Chu kỳ rà soát tối thiểu 7 ngày")
        @Max(value = 365, message = "Chu kỳ rà soát tối đa 365 ngày")
        Integer reviewCycleDays,

        List<@Size(max = 40, message = "Mỗi nhãn tối đa 40 ký tự") String> tags,

        @Size(max = 500, message = "Ghi chú thay đổi tối đa 500 ký tự")
        String changeNote
) {
}
