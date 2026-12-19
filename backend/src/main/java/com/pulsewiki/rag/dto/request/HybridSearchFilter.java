package com.pulsewiki.rag.dto.request;

import com.pulsewiki.document.model.enums.DocType;

import java.util.UUID;

/**
 * Bộ lọc tùy chọn khi người dùng tìm kiếm lai (Hybrid Search) trong {@code UC-12}.
 */
public record HybridSearchFilter(
        UUID departmentId,
        DocType docType
) {
    public static HybridSearchFilter empty() {
        return new HybridSearchFilter(null, null);
    }
}
