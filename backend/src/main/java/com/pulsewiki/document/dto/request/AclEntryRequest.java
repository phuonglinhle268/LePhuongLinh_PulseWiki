package com.pulsewiki.document.dto.request;

import com.pulsewiki.document.model.enums.AclGranteeType;
import com.pulsewiki.document.model.enums.AclPermission;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

/**
 * Một mục cấp quyền tường minh trong {@code document_acl} (KAN-24).
 */
public record AclEntryRequest(
        @NotNull(message = "Loại đối tượng chia sẻ không được để trống")
        AclGranteeType granteeType,

        @NotNull(message = "ID đối tượng chia sẻ không được để trống")
        UUID granteeId,

        @NotNull(message = "Quyền chia sẻ không được để trống")
        AclPermission permission
) {
}
