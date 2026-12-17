package com.pulsewiki.document.dto.response;

import com.pulsewiki.document.model.enums.AclGranteeType;
import com.pulsewiki.document.model.enums.AclPermission;

import java.time.Instant;
import java.util.UUID;

/**
 * Thông tin một quyền chia sẻ tường minh trong {@code document_acl}.
 */
public record DocumentAclResponse(
        UUID id,
        UUID documentId,
        AclGranteeType granteeType,
        UUID granteeId,
        AclPermission permission,
        Instant createdAt
) {
}
