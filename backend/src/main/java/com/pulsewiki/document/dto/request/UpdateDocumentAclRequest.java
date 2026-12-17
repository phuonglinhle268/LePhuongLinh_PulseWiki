package com.pulsewiki.document.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import java.util.List;

/**
 * Yêu cầu cập nhật toàn bộ danh sách chia sẻ tường minh {@code document_acl} cho tài liệu (KAN-24).
 */
public record UpdateDocumentAclRequest(
        @NotNull(message = "Danh sách quyền chia sẻ không được để trống")
        List<@Valid AclEntryRequest> entries
) {
}
