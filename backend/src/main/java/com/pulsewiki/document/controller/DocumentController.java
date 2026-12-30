package com.pulsewiki.document.controller;

import com.pulsewiki.auth.security.UserPrincipal;
import com.pulsewiki.common.dto.response.PagedResponse;
import com.pulsewiki.document.dto.request.CreateDocumentRequest;
import com.pulsewiki.document.dto.request.UpdateDocumentAclRequest;
import com.pulsewiki.document.dto.request.UpdateDocumentRequest;
import com.pulsewiki.document.dto.response.DocumentAclResponse;
import com.pulsewiki.document.dto.response.DocumentDetailResponse;
import com.pulsewiki.document.dto.response.DocumentSummaryResponse;
import com.pulsewiki.document.dto.response.ShareCandidateResponse;
import com.pulsewiki.document.model.enums.DocType;
import com.pulsewiki.document.model.enums.DocumentStatus;
import com.pulsewiki.document.model.enums.SecurityLevel;
import com.pulsewiki.document.service.DocumentService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * Controller cung cấp API CRUD Wiki nội bộ, kiểm soát 3 mức bảo mật, cờ {@code ai_indexable}
 * và chống ghi đè bằng {@code lock_version} (KAN-24 / UC-05).
 */
@RestController
@RequestMapping("/api/v1/documents")
public class DocumentController {

    private final DocumentService documentService;

    public DocumentController(DocumentService documentService) {
        this.documentService = documentService;
    }

    /** Lấy danh sách tài liệu Wiki theo quyền truy cập của người dùng hiện tại. */
    @GetMapping
    public ResponseEntity<PagedResponse<DocumentSummaryResponse>> listDocuments(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(required = false) UUID departmentId,
            @RequestParam(required = false) DocumentStatus status,
            @RequestParam(required = false) DocType docType,
            @RequestParam(required = false) SecurityLevel securityLevel,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return ResponseEntity.ok(documentService.listDocuments(
                principal, departmentId, status, docType, securityLevel, q, page, size
        ));
    }

    /** Xem chi tiết 1 tài liệu Wiki (kiểm tra org_id và 3 mức bảo mật + ACL). */
    @GetMapping("/{id}")
    public ResponseEntity<DocumentDetailResponse> getDocument(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID id
    ) {
        return ResponseEntity.ok(documentService.getDocument(principal, id));
    }

    /** Tạo mới tài liệu Wiki (Editor lưu nháp; Doc Owner / Company Admin có thể xuất bản). */
    @PostMapping
    public ResponseEntity<DocumentDetailResponse> createDocument(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody CreateDocumentRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(documentService.createDocument(principal, request));
    }

    /** Cập nhật tài liệu Wiki với Optimistic Locking ({@code lockVersion}). */
    @PutMapping("/{id}")
    public ResponseEntity<DocumentDetailResponse> updateDocument(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID id,
            @Valid @RequestBody UpdateDocumentRequest request
    ) {
        return ResponseEntity.ok(documentService.updateDocument(principal, id, request));
    }

    /** Lấy danh sách thành viên cùng tổ chức để chọn chia sẻ ACL ({@code document_acl}). */
    @GetMapping("/share-candidates")
    public ResponseEntity<List<ShareCandidateResponse>> listShareCandidates(
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        return ResponseEntity.ok(documentService.listShareCandidates(principal));
    }

    /** Cập nhật danh sách chia sẻ tường minh {@code document_acl} cho tài liệu. */
    @PutMapping("/{id}/acl")
    public ResponseEntity<List<DocumentAclResponse>> updateAcl(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID id,
            @Valid @RequestBody UpdateDocumentAclRequest request
    ) {
        return ResponseEntity.ok(documentService.updateAcl(principal, id, request));
    }
}
