package com.pulsewiki.platform.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

public record CreateEnterpriseRequestBody(
        @Email(message = "Email liên hệ không hợp lệ.")
        @Size(max = 180)
        String contactEmail,

        @Size(max = 1000)
        String note,

        @Min(value = 1, message = "Số thành viên tối thiểu là 1.")
        Integer maxMembers,

        @Min(value = 1, message = "Số phòng ban tối thiểu là 1.")
        Integer maxDepartments,

        @Min(value = 1, message = "Số tài liệu tối thiểu là 1.")
        Integer maxDocuments,

        @Min(value = 1, message = "Dung lượng tối thiểu là 1 GB.")
        Integer maxStorageGb,

        @Min(value = 0, message = "Hạn mức AI không được âm.")
        Integer monthlyAiQuota
) {
}
