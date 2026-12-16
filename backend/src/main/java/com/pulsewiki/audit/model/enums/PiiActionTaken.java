package com.pulsewiki.audit.model.enums;

/**
 * Hành động bảo vệ đã được PiiScannerService áp dụng sau khi đối chiếu chính sách PII của công ty (UC-20).
 */
public enum PiiActionTaken {

    /** Không phát hiện dữ liệu nhạy cảm — cho phép lưu và lập chỉ mục AI bình thường. */
    NONE,

    /** Chính sách công ty là BLOCK — chặn lưu/tải lên (HTTP 422 PII_BLOCKED). */
    BLOCKED,

    /** Chính sách công ty là MASK_BEFORE_AI — đã che mờ toàn bộ PII trước khi gửi sang AI API. */
    MASKED,

    /** Chính sách công ty là RESTRICTED_NO_AI — ép lưu mức RESTRICTED và khóa cứng ai_indexable = false. */
    RESTRICTED_NO_AI
}
