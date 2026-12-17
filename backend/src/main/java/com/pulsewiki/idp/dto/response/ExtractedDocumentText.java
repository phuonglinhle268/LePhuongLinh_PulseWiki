package com.pulsewiki.idp.dto.response;

import java.util.List;

/**
 * Kết quả trích xuất văn bản cục bộ từ tệp PDF / DOCX / TXT / MD hoặc đánh dấu cần OCR cho ảnh scan (KAN-28).
 */
public record ExtractedDocumentText(
        int pageCount,
        boolean requiresOcr,
        List<ExtractedPage> pages,
        String combinedText
) {
}
