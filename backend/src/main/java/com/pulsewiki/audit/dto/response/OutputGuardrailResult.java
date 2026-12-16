package com.pulsewiki.audit.dto.response;

import java.util.List;

/**
 * Kết quả của lớp bảo vệ đầu ra LLM (Output PII Guardrail — BR-CONS-05 / NFR-AI-01 / AT-08).
 *
 * @param redacted true nếu bộ lọc đã phải che mờ ít nhất 1 chuỗi nhạy cảm trong câu trả lời AI
 * @param safeOutput câu trả lời đã được làm sạch an toàn để trả về cho người dùng cuối
 * @param redactedFlags danh sách loại PII đã bị chặn/che mờ ở đầu ra (không chứa giá trị thô)
 */
public record OutputGuardrailResult(
        boolean redacted,
        String safeOutput,
        List<PiiFlagResponse> redactedFlags
) {
}
