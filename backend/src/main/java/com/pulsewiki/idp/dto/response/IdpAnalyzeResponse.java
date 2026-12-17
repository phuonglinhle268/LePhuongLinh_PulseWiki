package com.pulsewiki.idp.dto.response;

import com.pulsewiki.audit.dto.response.PiiScanResult;
import com.pulsewiki.document.model.enums.AllowedFileType;

import java.util.List;
import java.util.UUID;

/**
 * Kết quả phân tích Smart Upload (`POST /api/v1/idp/analyze`) trả về cho bước xem trước trước khi Commit (KAN-30):
 * - Khóa lưu trữ UUID tạm (`storageKey`), chữ ký file, số trang, cờ `requiresOcr`.
 * - Văn bản đã trích xuất & kết quả quét PII cục bộ (`PiiScanResult`).
 * - Metadata gợi ý từ AI (chỉ gửi bản đã che mờ PII).
 * - Tài liệu cũ tương đồng kèm đường dẫn (`/documents/{id}`) và 2 lựa chọn `UPDATE_VERSION` / `CREATE_NEW`.
 */
public record IdpAnalyzeResponse(
        String storageKey,
        String originalFilename,
        AllowedFileType fileType,
        String mimeType,
        long sizeBytes,
        String sha256Hash,
        UUID departmentId,
        int pageCount,
        boolean requiresOcr,
        boolean sensitiveDeclared,
        String extractedMarkdown,
        PiiScanResult piiScan,
        AiSuggestedMetadata suggestedMetadata,
        MatchedDocumentInfo matchedDocument,
        List<String> availableActions
) {
}
