package com.pulsewiki.document.dto.response;

import com.pulsewiki.document.model.enums.AllowedFileType;

/**
 * Kết quả xác thực Magic Bytes, dung lượng <= 10MB và mã băm SHA-256 của tệp tải lên (KAN-23).
 *
 * @param originalFilename tên tệp gốc đã làm sạch ký tự điều hướng đường dẫn
 * @param fileType định dạng thật được xác định qua Magic Bytes
 * @param extension phần mở rộng chuẩn (pdf, docx, png, jpg, txt, md)
 * @param mimeType MIME type chuẩn tương ứng
 * @param sizeBytes dung lượng tệp tính bằng byte
 * @param sha256Hash mã băm SHA-256 dạng hex chữ thường (64 ký tự) phục vụ chống trùng lặp
 */
public record ValidatedFileMetadata(
        String originalFilename,
        AllowedFileType fileType,
        String extension,
        String mimeType,
        long sizeBytes,
        String sha256Hash
) {
}
