package com.pulsewiki.auth.dto.request;

import com.pulsewiki.auth.model.enums.Role;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

public record CreateUserRequest(
        @NotBlank(message = "Họ tên không được để trống")
        @Size(min = 2, max = 150, message = "Họ tên phải có từ 2 đến 150 ký tự")
        @Pattern(
                regexp = "^\\s*\\p{L}+(?:\\s+\\p{L}+)*\\s*$",
                message = "Họ tên chỉ được chứa chữ cái và khoảng trắng, không chứa số hoặc ký tự đặc biệt (VD: Nguyễn Minh Quân)"
        )
        String fullName,

        @NotBlank(message = "Email không được để trống")
        @Email(
                regexp = "^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$",
                message = "Email không đúng định dạng. Vui lòng nhập theo mẫu: ten@tenmien.com (VD: nguyen.an@congty.vn)"
        )
        @Size(max = 180, message = "Email tối đa 180 ký tự")
        String email,

        @NotBlank(message = "Mật khẩu không được để trống")
        @Size(min = 8, max = 128, message = "Mật khẩu phải có từ 8 đến 128 ký tự")
        String password,

        @NotNull(message = "Vai trò không được để trống")
        Role role,

        @NotEmpty(message = "Phải gán ít nhất 1 phòng ban cố định")
        List<@NotNull(message = "ID phòng ban không được để trống") UUID> departmentIds
) {
}
