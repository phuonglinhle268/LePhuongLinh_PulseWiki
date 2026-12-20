package com.pulsewiki.document.dto.response;

/**
 * Một dòng trong kết quả Line-level Diff giữa hai phiên bản tài liệu (`KAN-40`).
 */
public record DiffLineItem(
        DiffChangeType type,
        Integer lineNumberFrom,
        Integer lineNumberTo,
        String content
) {
}
