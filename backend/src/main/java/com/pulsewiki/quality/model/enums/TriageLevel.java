package com.pulsewiki.quality.model.enums;

/**
 * 3 mức phân luồng kiểm duyệt tự động (Auto-Triage) khớp cột {@code document_versions.triage_level} (`UC-17B`, `AT-14`).
 */
public enum TriageLevel {
    AUTO_APPROVE,
    QUICK_REVIEW,
    STRICT_REVIEW
}
