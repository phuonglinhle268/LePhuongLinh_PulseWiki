package com.pulsewiki.auth.dto.request;

import com.pulsewiki.auth.model.enums.Role;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.util.List;
import java.util.UUID;

/**
 * Payload duyệt yêu cầu gia nhập công ty: chỉ định vai trò và phòng ban cho nhân sự mới (KAN-167).
 */
public record ApproveJoinRequestBody(
        @NotNull(message = "Vai trò không được để trống.")
        Role role,

        @NotEmpty(message = "Phải gán ít nhất 1 phòng ban cố định.")
        List<@NotNull(message = "ID phòng ban không được để trống.") UUID> departmentIds
) {
}
