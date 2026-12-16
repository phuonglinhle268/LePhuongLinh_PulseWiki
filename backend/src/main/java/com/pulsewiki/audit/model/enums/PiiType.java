package com.pulsewiki.audit.model.enums;

/**
 * Danh mục các loại dữ liệu cá nhân / nhạy cảm (PII) được bộ quét cục bộ phát hiện (UC-20 / NĐ 13/2023/NĐ-CP).
 * Mỗi loại gắn kèm nhãn thay thế cố định để che mờ trước khi gửi ra AI API.
 */
public enum PiiType {

    CCCD("[REDACTED_CCCD]", "Số Căn cước công dân (12 chữ số)"),
    CMND("[REDACTED_CMND]", "Số Chứng minh nhân dân cũ (9 chữ số)"),
    PHONE_VN("[REDACTED_PHONE]", "Số điện thoại di động Việt Nam"),
    PERSONAL_EMAIL("[REDACTED_EMAIL]", "Địa chỉ email cá nhân / nhân sự"),
    BANK_ACCOUNT("[REDACTED_BANK]", "Số tài khoản ngân hàng"),
    TAX_ID_VN("[REDACTED_TAX_ID]", "Mã số thuế cá nhân Việt Nam"),
    PERSONAL_SALARY("[REDACTED_SALARY]", "Thông tin bảng lương / thu nhập cá nhân");

    private final String redactionToken;
    private final String description;

    PiiType(String redactionToken, String description) {
        this.redactionToken = redactionToken;
        this.description = description;
    }

    /** Trả về nhãn thay thế khi áp dụng chính sách che mờ MASK_BEFORE_AI. */
    public String getRedactionToken() {
        return redactionToken;
    }

    /** Trả về mô tả tiếng Việt an toàn (không chứa giá trị thô) để hiển thị trên UI/Audit. */
    public String getDescription() {
        return description;
    }
}
