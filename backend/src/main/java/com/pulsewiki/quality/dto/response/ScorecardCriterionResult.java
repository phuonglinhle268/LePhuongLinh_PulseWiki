package com.pulsewiki.quality.dto.response;

import com.pulsewiki.quality.model.enums.TriageCriterionCode;

/**
 * Kết quả chấm từng tiêu chí trong AI Pre-Check Scorecard 5 tiêu chí (`UC-17B`).
 */
public record ScorecardCriterionResult(
        TriageCriterionCode code,
        String label,
        boolean passed,
        String detail
) {
}
