package com.pulsewiki.document.controller;

import com.pulsewiki.auth.security.UserPrincipal;
import com.pulsewiki.document.dto.response.DocumentAiSummaryResponse;
import com.pulsewiki.document.service.DocumentSummaryService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Controller cung cấp các tính năng trợ lý đọc &amp; rà soát tài liệu (M5: Tóm tắt AI `KAN-39`, So sánh phiên bản `KAN-40`).
 */
@RestController
@RequestMapping("/api/v1/documents")
public class DocumentAiAssistantController {

    private final DocumentSummaryService documentSummaryService;

    public DocumentAiAssistantController(DocumentSummaryService documentSummaryService) {
        this.documentSummaryService = documentSummaryService;
    }

    /**
     * Tóm tắt tài liệu bằng AI (ưu tiên cache {@code ai_summary}, khóa khi {@code ai_indexable = false}) — `UC-14`.
     */
    @PostMapping("/{id}/summarize")
    public ResponseEntity<DocumentAiSummaryResponse> summarize(
            @PathVariable UUID id,
            @RequestParam(required = false) UUID versionId
    ) {
        UserPrincipal principal = UserPrincipal.current();
        return ResponseEntity.ok(documentSummaryService.summarize(principal, id, versionId));
    }
}
