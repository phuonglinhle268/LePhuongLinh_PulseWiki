package com.pulsewiki.idp.dto.response;

/**
 * Một đoạn trích (chunk) đã chuẩn hóa kèm chỉ số thứ tự, số trang và tiêu đề mục gần nhất (KAN-28).
 */
public record DocumentChunkDraft(
        int chunkIndex,
        int pageNumber,
        String sectionTitle,
        String content
) {
}
