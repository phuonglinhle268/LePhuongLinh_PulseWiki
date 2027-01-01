package com.pulsewiki.platform.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.Map;

public record ApproveEnterpriseRequestBody(
        @NotNull(message = "Vui lòng cung cấp customLimits cho gói Enterprise.")
        Map<String, Integer> customLimits,

        @Size(max = 1000)
        String reviewNote
) {
}
