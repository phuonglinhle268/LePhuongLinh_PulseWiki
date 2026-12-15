package com.pulsewiki.auth.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateDepartmentRequest(
        @NotBlank(message = "Tên phòng ban không được để trống")
        @Size(min = 2, max = 120, message = "Tên phòng ban phải có từ 2 đến 120 ký tự")
        String name,

        @Size(max = 1000, message = "Mô tả phòng ban tối đa 1000 ký tự")
        String description
) {
}
