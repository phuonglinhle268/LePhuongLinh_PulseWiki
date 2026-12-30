package com.pulsewiki.auth.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Yêu cầu xin gia nhập không gian làm việc công ty bằng mã mời (POST /api/v1/auth/join-request, KAN-167).
 */
public record JoinRequestCreateRequest(
        @NotBlank(message = "Mã mời công ty không được để trống.")
        @Size(max = 32, message = "Mã mời tối đa 32 ký tự.")
        String inviteCode,

        @NotBlank(message = "Họ và tên không được để trống.")
        @Size(min = 2, max = 150, message = "Họ và tên phải từ 2 đến 150 ký tự.")
        String fullName,

        @NotBlank(message = "Email không được để trống.")
        @Email(message = "Email không đúng định dạng.")
        @Size(max = 180, message = "Email tối đa 180 ký tự.")
        String email,

        @NotBlank(message = "Mật khẩu không được để trống.")
        @Size(min = 8, max = 128, message = "Mật khẩu phải từ 8 đến 128 ký tự.")
        String password,

        @Size(max = 500, message = "Ghi chú tối đa 500 ký tự.")
        String note
) {
}
