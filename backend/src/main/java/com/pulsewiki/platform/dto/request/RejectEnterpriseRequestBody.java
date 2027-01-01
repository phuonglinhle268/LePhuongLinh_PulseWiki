package com.pulsewiki.platform.dto.request;

import jakarta.validation.constraints.Size;

public record RejectEnterpriseRequestBody(
        @Size(max = 1000)
        String reviewNote
) {
}
