package com.pulsewiki.audit.controller;

import com.pulsewiki.audit.dto.request.AuditLogQueryFilter;
import com.pulsewiki.audit.dto.response.AuditLogResponse;
import com.pulsewiki.audit.service.AuditLogService;
import com.pulsewiki.auth.security.UserPrincipal;
import com.pulsewiki.common.dto.response.PagedResponse;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.UUID;

/**
 * Controller tra cứu Nhật ký Kiểm toán bất biến (KAN-20 / UC-21 / BR-M7-01).
 *
 * <p>Chỉ cung cấp duy nhất phương thức GET (tuyệt đối không có PUT/PATCH/DELETE để bảo đảm tính bất biến).
 * Quyền truy cập: COMPANY_ADMIN (xem toàn công ty) và DOC_OWNER (xem trong phạm vi phòng ban phụ trách).
 */
@RestController
@RequestMapping("/api/v1/audit-logs")
public class AuditLogController {

    private final AuditLogService auditLogService;

    public AuditLogController(AuditLogService auditLogService) {
        this.auditLogService = auditLogService;
    }

    /**
     * Tra cứu nhật ký kiểm toán phân trang có lọc theo hành động, người thực hiện, đối tượng và khoảng thời gian.
     */
    @GetMapping
    @PreAuthorize("hasAnyRole('COMPANY_ADMIN', 'DOC_OWNER')")
    public ResponseEntity<PagedResponse<AuditLogResponse>> getAuditLogs(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) UUID actorId,
            @RequestParam(required = false) String targetType,
            @RequestParam(required = false) UUID targetId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(defaultValue = "0") Integer page,
            @RequestParam(defaultValue = "20") Integer size
    ) {
        AuditLogQueryFilter filter = new AuditLogQueryFilter(
                action, actorId, targetType, targetId, from, to, page, size
        );
        return ResponseEntity.ok(auditLogService.queryLogs(principal, filter));
    }

    /**
     * Xuất Nhật ký Kiểm toán ra tệp CSV chuẩn UTF-8 BOM (chỉ dành cho COMPANY_ADMIN, KAN-168 / UC-21).
     */
    @GetMapping("/export")
    @PreAuthorize("hasRole('COMPANY_ADMIN')")
    public ResponseEntity<byte[]> exportAuditLogsCsv(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) UUID actorId,
            @RequestParam(required = false) String targetType,
            @RequestParam(required = false) UUID targetId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to
    ) {
        AuditLogQueryFilter filter = new AuditLogQueryFilter(
                action, actorId, targetType, targetId, from, to, 0, 100
        );
        byte[] csvBytes = auditLogService.exportCsv(principal, filter);
        String timestamp = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")
                .withZone(ZoneId.of("Asia/Ho_Chi_Minh"))
                .format(Instant.now());
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(new MediaType("text", "csv", StandardCharsets.UTF_8));
        headers.setContentDisposition(
                ContentDisposition.attachment().filename("audit-logs-" + timestamp + ".csv").build()
        );
        return ResponseEntity.ok().headers(headers).body(csvBytes);
    }
}
