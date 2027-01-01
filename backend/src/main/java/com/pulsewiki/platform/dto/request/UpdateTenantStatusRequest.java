package com.pulsewiki.platform.dto.request;

import com.pulsewiki.auth.model.enums.OrganizationStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record UpdateTenantStatusRequest(
        @NotNull(message = "Trạng thái tổ chức không được để trống.")
        OrganizationStatus status,

        @Size(max = 500)
        String reason
) {
}
