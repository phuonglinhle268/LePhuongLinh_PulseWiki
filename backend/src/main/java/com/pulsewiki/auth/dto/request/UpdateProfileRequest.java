package com.pulsewiki.auth.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Payload cập nhật hồ sơ cá nhân (KAN-161).
 *
 * <p>Chỉ cho phép người dùng tự sửa {@code fullName} và {@code avatarUrl} (tùy chọn).
 * Các trường nhạy cảm như {@code role}, {@code orgId}, {@code departmentIds} cố tình không có
 * trong DTO để ngăn chặn tuyệt đối leo thang quyền qua Mass Assignment.
 */
public record UpdateProfileRequest(
        @NotBlank(message = "Họ và tên không được để trống.")
        @Size(min = 2, max = 150, message = "Họ và tên phải từ 2 đến 150 ký tự.")
        String fullName,

        @Size(max = 1000, message = "Đường dẫn ảnh đại diện tối đa 1000 ký tự.")
        String avatarUrl
) {
    public UpdateProfileRequest(String fullName) {
        this(fullName, null);
    }
}
