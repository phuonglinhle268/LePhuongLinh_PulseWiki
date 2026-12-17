package com.pulsewiki.idp.dto.response;

/**
 * Văn bản đã trích xuất cho từng trang của tài liệu (giữ nguyên số trang 1-based phục vụ trích dẫn RAG).
 */
public record ExtractedPage(
        int pageNumber,
        String text
) {
}
