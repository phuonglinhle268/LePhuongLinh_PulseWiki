package com.pulsewiki.document.controller;

import com.pulsewiki.auth.security.UserPrincipal;
import com.pulsewiki.document.dto.request.PublishNewVersionRequest;
import com.pulsewiki.document.dto.request.RollbackVersionRequest;
import com.pulsewiki.document.dto.request.VerifyDocumentRequest;
import com.pulsewiki.document.dto.response.DocumentDetailResponse;
import com.pulsewiki.document.dto.response.DocumentVersionResponse;
import com.pulsewiki.document.service.DocumentVersionService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * Controller quản lý lịch sử phiên bản ({@code CURRENT / SUPERSEDED}), phê duyệt ({@code verify}),
 * khôi phục ({@code rollback}), lưu trữ ({@code archive / restore}) và xóa mềm ({@code DELETE}) — KAN-25.
 */
@RestController
@RequestMapping("/api/v1/documents/{id}")
public class DocumentLifecycleController {

    private final DocumentVersionService versionService;

    public DocumentLifecycleController(DocumentVersionService versionService) {
        this.versionService = versionService;
    }

    /** Lấy danh sách toàn bộ phiên bản của tài liệu (bao gồm cả SUPERSEDED). */
    @GetMapping("/versions")
    public ResponseEntity<List<DocumentVersionResponse>> listVersions(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID id
    ) {
        return ResponseEntity.ok(versionService.listVersions(principal, id));
    }

    /** Phát hành phiên bản mới (tự động chuyển bản CURRENT cũ sang SUPERSEDED). */
    @PostMapping("/versions")
    public ResponseEntity<DocumentVersionResponse> createNewVersion(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID id,
            @Valid @RequestBody PublishNewVersionRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(versionService.createNewVersion(principal, id, request));
    }

    /** Xác nhận / xuất bản phiên bản tài liệu chính thức. */
    @PostMapping("/verify")
    public ResponseEntity<DocumentDetailResponse> verifyDocument(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID id,
            @RequestBody(required = false) VerifyDocumentRequest request
    ) {
        return ResponseEntity.ok(versionService.verifyDocument(principal, id, request));
    }

    /** Khôi phục nội dung từ phiên bản cũ (sinh phiên bản mới CURRENT, giữ nguyên lịch sử). */
    @PostMapping("/rollback")
    public ResponseEntity<DocumentDetailResponse> rollbackToVersion(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID id,
            @Valid @RequestBody RollbackVersionRequest request
    ) {
        return ResponseEntity.ok(versionService.rollbackToVersion(principal, id, request));
    }

    /** Lưu trữ tài liệu (Archive) và dọn chunks khỏi chỉ mục tìm kiếm. */
    @PostMapping("/archive")
    public ResponseEntity<DocumentDetailResponse> archiveDocument(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID id
    ) {
        return ResponseEntity.ok(versionService.archiveDocument(principal, id));
    }

    /** Khôi phục tài liệu đang ở trạng thái Lưu trữ (ARCHIVED). */
    @PostMapping("/restore")
    public ResponseEntity<DocumentDetailResponse> restoreDocument(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID id
    ) {
        return ResponseEntity.ok(versionService.restoreDocument(principal, id));
    }

    /** Xóa mềm tài liệu và xóa sạch {@code document_chunks}. */
    @DeleteMapping
    public ResponseEntity<Void> softDeleteDocument(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID id
    ) {
        versionService.softDeleteDocument(principal, id);
        return ResponseEntity.noContent().build();
    }
}
