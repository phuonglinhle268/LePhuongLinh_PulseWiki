package com.pulsewiki.document.dto.response;

import com.pulsewiki.document.model.enums.AllowedFileType;

/**
 * Thông tin tệp đã được lưu an toàn xuống kho lưu trữ bằng UUID key (KAN-23).
 *
 * @param storageKey khóa lưu trữ dạng {@code <orgId>/<uuid>.<ext>} (không chứa tên file client)
 * @param originalFilename tên tệp gốc đã làm sạch để hiển thị cho người dùng
 * @param fileType loại tệp đã xác thực bằng Magic Bytes
 * @param mimeType MIME type chuẩn
 * @param sizeBytes dung lượng tệp (bytes)
 * @param sha256Hash mã băm SHA-256 (64 ký tự hex)
 */
public record StoredFileResult(
        String storageKey,
        String originalFilename,
        AllowedFileType fileType,
        String mimeType,
        long sizeBytes,
        String sha256Hash
) {
}
