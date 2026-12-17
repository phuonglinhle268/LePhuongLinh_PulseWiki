package com.pulsewiki.document.model.enums;

/**
 * Trạng thái vòng đời của tài liệu (DRAFT -> VERIFIED / NEEDS_REVIEW / CONFLICT / ARCHIVED / DELETED).
 */
public enum DocumentStatus {
    DRAFT,
    SCHEDULED,
    VERIFIED,
    NEEDS_REVIEW,
    CONFLICT,
    ARCHIVED,
    DELETED
}
