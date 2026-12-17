package com.pulsewiki.document.dto.response;

/**
 * Gói dữ liệu tệp gốc trả về cho Controller khi tải xuống (KAN-26).
 */
public record DownloadedFilePayload(
        byte[] content,
        String downloadFilename,
        String mimeType
) {
}
