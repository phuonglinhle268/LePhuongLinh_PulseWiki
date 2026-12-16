package com.pulsewiki.audit.dto.response;

import com.pulsewiki.audit.model.enums.PiiActionTaken;
import com.pulsewiki.auth.model.enums.PiiPolicy;

import java.util.List;

/**
 * Kết quả tổng hợp sau khi chạy bộ quét PII cục bộ Pre-LLM (UC-20).
 *
 * @param piiDetected true nếu phát hiện ít nhất 1 loại PII hoặc bảng lương cá nhân
 * @param payrollDetected true nếu tài liệu có cấu trúc bảng lương / phiếu lương cá nhân
 * @param appliedPolicy chính sách PII của công ty đã được áp dụng
 * @param actionTaken hành động bảo vệ đã thực thi (NONE / BLOCKED / MASKED / RESTRICTED_NO_AI)
 * @param aiAllowed true nếu được phép đưa bản văn bản an toàn sang AI API / RAG
 * @param forceRestricted true nếu hệ thống bắt buộc chuyển tài liệu sang mức RESTRICTED
 * @param flags danh sách cờ PII an toàn (không chứa giá trị thô)
 * @param sanitizedTextForAi văn bản đã che mờ sẵn sàng gửi AI (null nếu bị BLOCK hoặc RESTRICTED_NO_AI)
 */
public record PiiScanResult(
        boolean piiDetected,
        boolean payrollDetected,
        PiiPolicy appliedPolicy,
        PiiActionTaken actionTaken,
        boolean aiAllowed,
        boolean forceRestricted,
        List<PiiFlagResponse> flags,
        String sanitizedTextForAi
) {
}
