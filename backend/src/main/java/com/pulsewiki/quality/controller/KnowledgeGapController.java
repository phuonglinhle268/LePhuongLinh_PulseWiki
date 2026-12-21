package com.pulsewiki.quality.controller;

import com.pulsewiki.auth.security.UserPrincipal;
import com.pulsewiki.quality.dto.request.DismissKnowledgeGapRequest;
import com.pulsewiki.quality.dto.request.ResolveKnowledgeGapRequest;
import com.pulsewiki.quality.dto.response.KnowledgeGapItemResponse;
import com.pulsewiki.quality.service.KnowledgeGapAdminService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * Controller quản trị hàng đợi {@code Knowledge Gap} (`/api/v1/knowledge-gaps`, UC-19, KAN-44).
 */
@RestController
@RequestMapping("/api/v1/knowledge-gaps")
public class KnowledgeGapController {

    private final KnowledgeGapAdminService knowledgeGapAdminService;

    public KnowledgeGapController(KnowledgeGapAdminService knowledgeGapAdminService) {
        this.knowledgeGapAdminService = knowledgeGapAdminService;
    }

    @GetMapping
    public ResponseEntity<List<KnowledgeGapItemResponse>> listGaps(
            @RequestParam(required = false) String status
    ) {
        UserPrincipal principal = UserPrincipal.current();
        return ResponseEntity.ok(knowledgeGapAdminService.listGaps(principal, status));
    }

    @PostMapping("/{id}/resolve")
    public ResponseEntity<KnowledgeGapItemResponse> resolveGap(
            @PathVariable UUID id,
            @Valid @RequestBody ResolveKnowledgeGapRequest request
    ) {
        UserPrincipal principal = UserPrincipal.current();
        return ResponseEntity.ok(knowledgeGapAdminService.resolveGap(principal, id, request.resolvedDocumentId()));
    }

    @PostMapping("/{id}/dismiss")
    public ResponseEntity<KnowledgeGapItemResponse> dismissGap(
            @PathVariable UUID id,
            @Valid @RequestBody DismissKnowledgeGapRequest request
    ) {
        UserPrincipal principal = UserPrincipal.current();
        return ResponseEntity.ok(knowledgeGapAdminService.dismissGap(principal, id, request.reason()));
    }
}
