package com.pulsewiki.audit.dto.response;

import com.pulsewiki.audit.model.enums.PiiType;

import java.util.List;

/**
 * Cờ cảnh báo PII an toàn trả về cho người dùng và lưu vào metadata_jsonb / pii_flags_jsonb.
 *
 * <p>Quy tắc bất biến (UC-20 / Rule 3): Chỉ ghi loại PII, số lượng xuất hiện và số thứ tự dòng (1-based),
 * TUYỆT ĐỐI không lưu hay trả về giá trị dữ liệu nhạy cảm gốc.
 */
public record PiiFlagResponse(
        PiiType type,
        int count,
        List<Integer> lineNumbers,
        String description
) {
}
