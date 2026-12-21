package com.pulsewiki.billing.dto.response;

import com.pulsewiki.billing.model.enums.BillingCycle;
import com.pulsewiki.billing.model.enums.SubscriptionStatus;

import java.time.Instant;

/**
 * Thông tin gói cước đang hoạt động &amp; hạn mức thực tế (gồm Add-on) của tổ chức (`GET /api/v1/billing/subscription`).
 */
public record BillingSubscriptionResponse(
        String planCode,
        String planName,
        BillingCycle billingCycle,
        SubscriptionStatus status,
        int extraSeats,
        int extraStorageGb,
        int extraAiQuota,
        int maxMembers,
        int maxDepartments,
        int maxDocuments,
        int maxStorageGb,
        int monthlyAiQuota,
        Instant currentPeriodEnd
) {
}
