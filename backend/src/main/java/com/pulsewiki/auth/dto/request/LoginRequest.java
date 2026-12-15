package com.pulsewiki.auth.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

public record LoginRequest(
        @NotBlank(message = "Email không được để trống")
        @Email(
                regexp = "^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$",
                message = "Email không đúng định dạng. Vui lòng nhập theo mẫu: ten@tenmien.com (VD: nguyen.an@congty.vn)"
        )
        String email,

        @NotBlank(message = "Mật khẩu không được để trống")
        String password
) {
}
