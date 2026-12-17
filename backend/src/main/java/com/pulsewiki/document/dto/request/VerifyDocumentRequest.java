package com.pulsewiki.document.dto.request;

import java.util.UUID;

/**
 * Yêu cầu xuất bản / xác nhận phiên bản tài liệu (KAN-25 / UC-07).
 */
public record VerifyDocumentRequest(
        UUID versionId,
        Integer lockVersion
) {
}
