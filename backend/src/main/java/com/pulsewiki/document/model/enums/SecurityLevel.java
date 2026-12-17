package com.pulsewiki.document.model.enums;

/**
 * 3 mức độ bảo mật tài liệu bắt buộc (BR-M4-01 / SRS §4.2).
 */
public enum SecurityLevel {
    /** Mọi thành viên trong cùng công ty đều có quyền đọc. */
    PUBLIC_ORG,
    /** Chỉ thành viên thuộc phòng ban sở hữu tài liệu hoặc được chia sẻ qua ACL. */
    DEPARTMENT,
    /** Tài liệu mật: chỉ Owner, Company Admin và người/phòng ban được cấp quyền tường minh trong document_acl. */
    RESTRICTED
}
