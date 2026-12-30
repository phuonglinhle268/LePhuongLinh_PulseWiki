package com.pulsewiki.auth.dto.response;

import com.pulsewiki.auth.model.enums.Role;
import com.pulsewiki.auth.model.enums.UserStatus;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Thông tin hồ sơ cá nhân trả về cho cả 5 vai trò (KAN-161).
 *
 * <p>Với {@code SYSTEM_ADMIN}, các trường {@code orgId}, {@code orgName}, {@code orgSlug}
 * là {@code null} và {@code departments} là danh sách rỗng.
 */
public record ProfileResponse(
        UUID id,
        UUID orgId,
        String orgName,
        String orgSlug,
        String email,
        String fullName,
        String avatarUrl,
        Role role,
        UserStatus status,
        int tokenVersion,
        List<DepartmentSummary> departments,
        Instant createdAt
) {
    /**
     * Thông tin tóm tắt phòng ban trực thuộc để hiển thị trên trang Hồ sơ Cá nhân.
     */
    public record DepartmentSummary(
            UUID id,
            String name
    ) {
    }
}
