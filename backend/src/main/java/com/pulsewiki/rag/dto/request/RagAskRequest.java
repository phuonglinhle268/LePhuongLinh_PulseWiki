package com.pulsewiki.rag.dto.request;

import com.pulsewiki.document.model.enums.DocType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/**
 * Yêu cầu hỏi đáp Hybrid RAG từ người dùng (`POST /api/v1/rag/ask`, UC-12).
 */
public record RagAskRequest(
        @NotBlank(message = "Câu hỏi không được để trống.")
        @Size(max = 1000, message = "Câu hỏi tối đa 1000 ký tự.")
        String question,
        UUID departmentId,
        DocType docType
) {
}
