package com.pulsewiki.auth.dto.request;

import com.pulsewiki.auth.model.enums.PiiPolicy;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record UpdateOrgSettingsRequest(
        @NotNull(message = "Chu kỳ rà soát không được để trống")
        @Min(value = 7, message = "Chu kỳ rà soát tối thiểu 7 ngày")
        @Max(value = 365, message = "Chu kỳ rà soát tối đa 365 ngày")
        Integer reviewCycleDays,

        @NotNull(message = "Chính sách PII không được để trống")
        PiiPolicy piiPolicy,

        @NotNull(message = "Ngưỡng điểm Rerank tối thiểu không được để trống")
        @DecimalMin(value = "0.30", message = "Ngưỡng điểm Rerank tối thiểu là 0.30")
        @DecimalMax(value = "0.80", message = "Ngưỡng điểm Rerank tối đa là 0.80")
        Double ragMinRerankScore,

        @Size(max = 120, message = "Tên miền email tối đa 120 ký tự")
        @Pattern(
                regexp = "^(?:|[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,})$",
                message = "Tên miền email không đúng định dạng (VD: alpha.vn)"
        )
        String allowedEmailDomain
) {
}
