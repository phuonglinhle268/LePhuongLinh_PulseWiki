package com.pulsewiki.auth.dto.response;

import com.pulsewiki.auth.model.enums.PiiPolicy;

import java.util.UUID;

public record OrgSettingsResponse(
        UUID orgId,
        String orgName,
        String slug,
        String joinCode,
        String allowedEmailDomain,
        int reviewCycleDays,
        PiiPolicy piiPolicy,
        double ragMinRerankScore
) {
}
