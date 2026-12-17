package com.pulsewiki.document.model.enums;

/**
 * Trạng thái lập chỉ mục Vector AI của tài liệu (tách transaction TX1/TX2 theo BR-CONS-01).
 */
public enum IndexStatus {
    PENDING,
    INDEXED,
    FAILED,
    SKIPPED
}
