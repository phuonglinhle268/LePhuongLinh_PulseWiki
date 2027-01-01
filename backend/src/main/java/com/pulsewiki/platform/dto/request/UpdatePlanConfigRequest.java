package com.pulsewiki.platform.dto.request;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record UpdatePlanConfigRequest(
        @NotBlank(message = "Tên gói cước không được để trống.")
        @Size(max = 100)
        String name,

        @Min(value = 0, message = "Giá tháng không được âm.")
        int monthlyPrice,

        @Min(value = 0, message = "Giá năm không được âm.")
        int yearlyPrice,

        @Min(value = 1, message = "Số thành viên tối đa phải >= 1.")
        int maxMembers,

        @Min(value = 1, message = "Số phòng ban tối đa phải >= 1.")
        int maxDepartments,

        @Min(value = 1, message = "Số tài liệu tối đa phải >= 1.")
        int maxDocuments,

        @Min(value = 1, message = "Dung lượng tối đa (GB) phải >= 1.")
        int maxStorageGb,

        @Min(value = 0, message = "Hạn mức AI hàng tháng không được âm.")
        int monthlyAiQuota
) {
}
