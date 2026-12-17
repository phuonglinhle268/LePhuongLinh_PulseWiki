package com.pulsewiki.document.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Yêu cầu tạo phiên bản mới cho tài liệu đã tồn tại (v2.0, v3.0...) không xóa bản cũ (BR-M2-01 / KAN-25).
 */
public record PublishNewVersionRequest(
        @NotNull(message = "Thiếu lockVersion để kiểm soát xung đột ghi đè")
        Integer lockVersion,

        @NotBlank(message = "Nội dung phiên bản mới không được để trống")
        String contentMarkdown,

        @Size(max = 500, message = "Ghi chú thay đổi tối đa 500 ký tự")
        String changeNote,

        @Size(max = 255, message = "Khóa lưu trữ tệp tối đa 255 ký tự")
        String fileStorageKey,

        Boolean publish
) {
}
