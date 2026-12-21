package com.pulsewiki.quality.dto.response;

import com.pulsewiki.quality.model.enums.ImpactLevel;
import com.pulsewiki.quality.model.enums.TriageLevel;

import java.util.List;

/**
 * Kết quả đánh giá Auto-Triage 3 mức và bảng điểm 5 tiêu chí (`UC-17B`, `KAN-41`),
 * kèm {@code qualityScorecardJson} để lưu trực tiếp vào {@code document_versions.quality_scorecard_jsonb}.
 */
public record AutoTriageResult(
        TriageLevel triageLevel,
        ImpactLevel impactLevel,
        int passedCount,
        int totalCriteria,
        List<ScorecardCriterionResult> criteria,
        String reasonSummary,
        String qualityScorecardJson
) {
}
