package com.pulsewiki.audit.dto.request;

import com.pulsewiki.auth.model.enums.PiiPolicy;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * DTO yêu cầu quét thử PII cục bộ (phục vụ màn hình Quản trị chính sách PII & kiểm thử Postman).
 *
 * @param content nội dung văn bản cần quét cục bộ (tối đa 50.000 ký tự)
 * @param overridePolicy chính sách PII muốn mô phỏng; nếu để null sẽ tự lấy theo cấu hình công ty
 * @param enforce nếu true và chính sách là BLOCK thì ném ngay lỗi 422 PII_BLOCKED
 */
public record PiiScanPreviewRequest(
        @NotBlank(message = "Nội dung cần quét không được để trống")
        @Size(max = 50000, message = "Nội dung quét tối đa 50.000 ký tự")
        String content,

        PiiPolicy overridePolicy,

        Boolean enforce
) {
}
