package com.pulsewiki.document.dto.response;

/**
 * Loại thay đổi của từng dòng khi so sánh hai phiên bản tài liệu (`UC-15`, `KAN-40`).
 */
public enum DiffChangeType {
    UNCHANGED,
    ADDED,
    REMOVED
}
