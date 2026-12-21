package com.pulsewiki.quality.dto.request;

import com.pulsewiki.auth.model.enums.PiiPolicy;
import com.pulsewiki.document.model.enums.DocType;
import com.pulsewiki.document.model.enums.SecurityLevel;

import java.time.LocalDate;
import java.util.UUID;

/**
 * Đầu vào cho {@code AutoTriageService} chấm Scorecard 5 tiêu chí &amp; phân luồng 3 mức duyệt (`UC-17B`, `KAN-41`).
 */
public record AutoTriageRequest(
        String title,
        DocType docType,
        UUID departmentId,
        SecurityLevel securityLevel,
        LocalDate effectiveDate,
        String newContent,
        String previousContent,
        boolean hasConflict,
        PiiPolicy piiPolicy
) {
}
