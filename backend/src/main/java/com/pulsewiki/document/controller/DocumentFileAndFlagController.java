package com.pulsewiki.document.controller;

import com.pulsewiki.auth.security.UserPrincipal;
import com.pulsewiki.document.dto.request.FlagDocumentRequest;
import com.pulsewiki.document.dto.response.DownloadedFilePayload;
import com.pulsewiki.document.dto.response.FlagDocumentResponse;
import com.pulsewiki.document.service.DocumentFileAndFlagService;
import jakarta.validation.Valid;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * Controller xử lý tải tệp gốc có kiểm tra quyền (cho cả bản CURRENT & SUPERSEDED)
 * và gắn cờ báo lỗi tài liệu ({@code flag}) — KAN-26.
 */
@RestController
@RequestMapping("/api/v1/documents/{id}")
public class DocumentFileAndFlagController {

    private final DocumentFileAndFlagService fileAndFlagService;

    public DocumentFileAndFlagController(DocumentFileAndFlagService fileAndFlagService) {
        this.fileAndFlagService = fileAndFlagService;
    }

    /** Tải tệp đính kèm gốc của phiên bản hiện hành. */
    @GetMapping("/file")
    public ResponseEntity<byte[]> downloadCurrentFile(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID id
    ) {
        return toFileResponse(fileAndFlagService.downloadOriginalFile(principal, id, null));
    }

    /** Tải tệp đính kèm gốc của một phiên bản cụ thể (hỗ trợ cả bản lịch sử SUPERSEDED). */
    @GetMapping("/versions/{versionId}/file")
    public ResponseEntity<byte[]> downloadVersionFile(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID id,
            @PathVariable UUID versionId
    ) {
        return toFileResponse(fileAndFlagService.downloadOriginalFile(principal, id, versionId));
    }

    /** Gắn cờ báo lỗi / thông tin lỗi thời trên tài liệu và thông báo cho Chủ sở hữu. */
    @PostMapping("/flag")
    public ResponseEntity<FlagDocumentResponse> flagDocument(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID id,
            @Valid @RequestBody FlagDocumentRequest request
    ) {
        return ResponseEntity.ok(fileAndFlagService.flagDocument(principal, id, request));
    }

    private ResponseEntity<byte[]> toFileResponse(DownloadedFilePayload payload) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.parseMediaType(payload.mimeType()));
        headers.setContentDisposition(
                ContentDisposition.attachment()
                        .filename(payload.downloadFilename(), StandardCharsets.UTF_8)
                        .build()
        );
        return ResponseEntity.ok().headers(headers).body(payload.content());
    }
}
