package com.pulsewiki.rag.controller;

import com.pulsewiki.auth.security.UserPrincipal;
import com.pulsewiki.rag.dto.request.RagAskRequest;
import com.pulsewiki.rag.dto.response.RagAskResponse;
import com.pulsewiki.rag.service.RagService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Controller cung cấp API Hỏi đáp Hybrid RAG có lọc quyền trước truy xuất (`POST /api/v1/rag/ask`, KAN-36).
 */
@RestController
@RequestMapping("/api/v1/rag")
public class RagController {

    private final RagService ragService;

    public RagController(RagService ragService) {
        this.ragService = ragService;
    }

    /**
     * Nhận câu hỏi tiếng Việt (tối đa 1000 ký tự), trả về câu trả lời kèm trích dẫn {@code [1]..[n]}
     * hoặc kết quả fallback Keyword FTS nếu dịch vụ AI tạm bận / hết hạn mức.
     */
    @PostMapping("/ask")
    public ResponseEntity<RagAskResponse> ask(@Valid @RequestBody RagAskRequest request) {
        UserPrincipal principal = UserPrincipal.current();
        return ResponseEntity.ok(ragService.ask(principal, request));
    }
}
