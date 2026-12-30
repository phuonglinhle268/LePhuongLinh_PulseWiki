package com.pulsewiki.document.dto.response;

import com.pulsewiki.auth.model.enums.Role;

import java.util.UUID;

/**
 * Thông tin tối giản của thành viên trong cùng tổ chức để chọn chia sẻ quyền {@code document_acl} (KAN-165).
 */
public record ShareCandidateResponse(
        UUID id,
        String fullName,
        String email,
        Role role
) {
}
