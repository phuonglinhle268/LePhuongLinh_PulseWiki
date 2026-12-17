package com.pulsewiki.idp.controller;

import com.pulsewiki.auth.security.UserPrincipal;
import com.pulsewiki.idp.dto.response.IdpAnalyzeResponse;
import com.pulsewiki.idp.service.IdpAnalyzeService;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.UUID;

/**
 * Controller cung cấp quy trình Smart Upload IDP 2 bước:
 * - Bước 1 (`POST /api/v1/idp/analyze`): Xác thực Magic Bytes, OCR an toàn, quét PII cục bộ, gợi ý Metadata & phát hiện tài liệu cũ.
 */
@RestController
@RequestMapping("/api/v1/idp")
public class IdpController {

    private final IdpAnalyzeService idpAnalyzeService;

    public IdpController(IdpAnalyzeService idpAnalyzeService) {
        this.idpAnalyzeService = idpAnalyzeService;
    }

    /** Phân tích tệp tải lên trước khi người dùng xác nhận lưu/tạo phiên bản mới. */
    @PostMapping(value = "/analyze", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<IdpAnalyzeResponse> analyze(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam("file") MultipartFile file,
            @RequestParam("departmentId") UUID departmentId,
            @RequestParam(value = "sensitiveDeclared", defaultValue = "false") boolean sensitiveDeclared
    ) {
        return ResponseEntity.ok(idpAnalyzeService.analyze(principal, file, departmentId, sensitiveDeclared));
    }
}
