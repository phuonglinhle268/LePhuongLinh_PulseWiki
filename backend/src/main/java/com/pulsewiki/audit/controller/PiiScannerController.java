package com.pulsewiki.audit.controller;

import com.pulsewiki.audit.dto.request.PiiScanPreviewRequest;
import com.pulsewiki.audit.dto.response.PiiScanResult;
import com.pulsewiki.audit.service.PiiScannerService;
import com.pulsewiki.auth.dto.response.OrgSettingsResponse;
import com.pulsewiki.auth.model.enums.PiiPolicy;
import com.pulsewiki.auth.security.UserPrincipal;
import com.pulsewiki.auth.service.OrgSettingsService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Controller cung cấp API quét thử PII cục bộ theo chính sách của công ty (KAN-19 / UC-20).
 *
 * <p>Hỗ trợ Quản trị viên / Doc Owner / Editor kiểm tra trực quan 3 chính sách
 * BLOCK / MASK_BEFORE_AI / RESTRICTED_NO_AI trên giao diện Quản trị và Postman
 * mà không ghi nội dung thô hay raw PII vào bất kỳ log nào.
 */
@RestController
@RequestMapping("/api/v1/security/pii")
public class PiiScannerController {

    private final PiiScannerService piiScannerService;
    private final OrgSettingsService orgSettingsService;

    public PiiScannerController(PiiScannerService piiScannerService, OrgSettingsService orgSettingsService) {
        this.piiScannerService = piiScannerService;
        this.orgSettingsService = orgSettingsService;
    }

    /**
     * Quét PII cục bộ trên văn bản gửi lên.
     * Nếu không truyền overridePolicy, tự động đọc chính sách pii_policy hiện hành của công ty từ DB.
     */
    @PostMapping("/scan")
    @PreAuthorize("hasAnyRole('COMPANY_ADMIN', 'DOC_OWNER', 'EDITOR')")
    public ResponseEntity<PiiScanResult> scanPreview(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody PiiScanPreviewRequest request
    ) {
        // Lấy chính sách mặc định từ công ty của user (tuyệt đối không nhận orgId từ client)
        OrgSettingsResponse orgSettings = orgSettingsService.getSettings(principal);
        PiiPolicy effectivePolicy = request.overridePolicy() != null
                ? request.overridePolicy()
                : orgSettings.piiPolicy();

        // Nếu enforce = true và chính sách là BLOCK thì trả về 422 PII_BLOCKED
        if (Boolean.TRUE.equals(request.enforce())) {
            return ResponseEntity.ok(piiScannerService.scanAndEnforce(request.content(), effectivePolicy));
        }
        return ResponseEntity.ok(piiScannerService.scan(request.content(), effectivePolicy));
    }
}
