package com.pulsewiki.billing.dto.request;

import com.pulsewiki.billing.model.enums.BillingCycle;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

/**
 * Yêu cầu nâng cấp gói cước / mua Add-on mock (`POST /api/v1/billing/upgrade`, KAN-46).
 */
public record UpgradePlanRequest(
        @NotBlank(message = "Thiếu mã gói cước (FREE / PRO / BUSINESS).")
        String planCode,
        BillingCycle billingCycle,
        @Min(value = 0, message = "extraSeats không được âm.")
        int extraSeats,
        @Min(value = 0, message = "extraStorageGb không được âm.")
        int extraStorageGb,
        @Min(value = 0, message = "extraAiQuota không được âm.")
        int extraAiQuota
) {
}
