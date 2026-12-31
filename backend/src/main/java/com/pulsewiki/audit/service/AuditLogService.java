package com.pulsewiki.audit.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pulsewiki.audit.dto.request.AuditLogQueryFilter;
import com.pulsewiki.audit.dto.response.AuditLogResponse;
import com.pulsewiki.audit.repository.AuditLogQueryRepository;
import com.pulsewiki.auth.security.UserPrincipal;
import com.pulsewiki.common.dto.response.PagedResponse;
import com.pulsewiki.common.exception.ApiException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Dịch vụ nghiệp vụ tra cứu & xuất CSV Nhật ký Kiểm toán (Audit Log — KAN-20, KAN-168 / UC-21).
 */
@Service
public class AuditLogService {

    private static final int DEFAULT_PAGE = 0;
    private static final int DEFAULT_SIZE = 20;
    private static final int MAX_SIZE = 100;
    private static final int EXPORT_MAX_ROWS = 5000;
    private static final ZoneId VN_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final DateTimeFormatter VN_DATE_FORMATTER =
            DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss").withZone(VN_ZONE);

    private static final Map<String, String> ACTION_LABELS = Map.ofEntries(
            Map.entry("LOGIN", "Đăng nhập hệ thống"),
            Map.entry("LOGIN_FAILED", "Đăng nhập thất bại"),
            Map.entry("LOGIN_LOCKED", "Khóa tạm thời do sai mật khẩu"),
            Map.entry("CHANGE_PASSWORD", "Đổi mật khẩu"),
            Map.entry("UPDATE_PROFILE", "Cập nhật hồ sơ cá nhân"),
            Map.entry("REVOKE_SESSIONS", "Thu hồi toàn bộ phiên đăng nhập"),
            Map.entry("CREATE_USER", "Tạo tài khoản nhân sự"),
            Map.entry("UPDATE_USER_ACCESS", "Cập nhật quyền / phòng ban nhân sự"),
            Map.entry("DEACTIVATE_USER", "Vô hiệu hóa nhân sự (Offboarding)"),
            Map.entry("IMPORT_USERS_CSV", "Import danh sách nhân sự CSV"),
            Map.entry("SUBMIT_JOIN_REQUEST", "Gửi yêu cầu gia nhập bằng mã mời"),
            Map.entry("APPROVE_JOIN_REQUEST", "Duyệt yêu cầu gia nhập"),
            Map.entry("REJECT_JOIN_REQUEST", "Từ chối yêu cầu gia nhập"),
            Map.entry("ROTATE_JOIN_CODE", "Tạo lại mã mời công ty"),
            Map.entry("CREATE_DEPARTMENT", "Tạo phòng ban"),
            Map.entry("UPDATE_DEPARTMENT", "Cập nhật phòng ban"),
            Map.entry("DELETE_DEPARTMENT", "Xóa phòng ban"),
            Map.entry("UPDATE_ORG_SETTINGS", "Cập nhật cấu hình công ty"),
            Map.entry("UPDATE_DOCUMENT_ACL", "Cập nhật quyền chia sẻ tài liệu (ACL)"),
            Map.entry("EXPORT_AUDIT_LOG", "Xuất nhật ký kiểm toán CSV"),
            Map.entry("UPGRADE_PLAN", "Chuyển / nâng cấp gói cước")
    );

    private final AuditLogQueryRepository auditLogQueryRepository;
    private final PiiScannerService piiScannerService;
    private final AuditEventService auditEventService;
    private final ObjectMapper objectMapper;

    public AuditLogService(AuditLogQueryRepository auditLogQueryRepository) {
        this(auditLogQueryRepository, null, null, new ObjectMapper());
    }

    @Autowired
    public AuditLogService(
            AuditLogQueryRepository auditLogQueryRepository,
            PiiScannerService piiScannerService,
            AuditEventService auditEventService,
            ObjectMapper objectMapper
    ) {
        this.auditLogQueryRepository = auditLogQueryRepository;
        this.piiScannerService = piiScannerService;
        this.auditEventService = auditEventService;
        this.objectMapper = objectMapper;
    }

    /**
     * Tra cứu nhật ký kiểm toán của công ty hiện hành theo bộ lọc & phân trang.
     */
    @Transactional(readOnly = true)
    public PagedResponse<AuditLogResponse> queryLogs(UserPrincipal principal, AuditLogQueryFilter filter) {
        UUID orgId = requireOrgId(principal);
        validateDateRange(filter);

        int safePage = (filter == null || filter.page() == null || filter.page() < 0) ? DEFAULT_PAGE : filter.page();
        int requestedSize = (filter == null || filter.size() == null) ? DEFAULT_SIZE : filter.size();
        int safeSize = Math.max(1, Math.min(requestedSize, MAX_SIZE));

        return auditLogQueryRepository.findLogs(orgId, principal, filter, safePage, safeSize);
    }

    /**
     * Xuất Nhật ký Kiểm toán ra tệp CSV chuẩn UTF-8 có BOM cho Excel tiếng Việt (KAN-168 / UC-21).
     * Lọc sạch PII trước khi xuất và ghi nhận sự kiện {@code EXPORT_AUDIT_LOG}.
     */
    @Transactional
    public byte[] exportCsv(UserPrincipal principal, AuditLogQueryFilter filter) {
        UUID orgId = requireOrgId(principal);
        validateDateRange(filter);

        List<AuditLogResponse> allRows = new ArrayList<>();
        int page = 0;
        while (allRows.size() < EXPORT_MAX_ROWS) {
            PagedResponse<AuditLogResponse> batch =
                    auditLogQueryRepository.findLogs(orgId, principal, filter, page, MAX_SIZE);
            if (batch.items().isEmpty()) {
                break;
            }
            for (AuditLogResponse item : batch.items()) {
                allRows.add(item);
                if (allRows.size() >= EXPORT_MAX_ROWS) {
                    break;
                }
            }
            if (page + 1 >= batch.totalPages()) {
                break;
            }
            page++;
        }

        StringBuilder csv = new StringBuilder();
        csv.append('\uFEFF'); // UTF-8 BOM để Excel tiếng Việt hiển thị đúng dấu
        csv.append("Thời gian (Giờ VN),Mã hành động,Mô tả thao tác,Người thực hiện,Email,Đối tượng,Mã đối tượng,Chi tiết\n");

        for (AuditLogResponse row : allRows) {
            String timeStr = row.createdAt() == null ? "" : VN_DATE_FORMATTER.format(row.createdAt());
            String actionCode = row.action() == null ? "" : row.action();
            String actionLabel = ACTION_LABELS.getOrDefault(actionCode, actionCode);
            String actorName = sanitizePii(row.actorFullName());
            String actorEmail = row.actorEmail() == null ? "" : row.actorEmail();
            String readableDetails = sanitizePii(formatMetadataReadable(row.metadata()));

            csv.append(csvCell(timeStr)).append(',')
                    .append(csvCell(actionCode)).append(',')
                    .append(csvCell(actionLabel)).append(',')
                    .append(csvCell(actorName)).append(',')
                    .append(csvCell(actorEmail)).append(',')
                    .append(csvCell(row.targetType())).append(',')
                    .append(csvCell(row.targetId() == null ? "" : row.targetId().toString())).append(',')
                    .append(csvCell(readableDetails)).append('\n');
        }

        auditEventService.record(
                orgId,
                principal.userId(),
                "EXPORT_AUDIT_LOG",
                "AUDIT_LOG",
                null,
                Map.of("exportedRows", allRows.size())
        );

        return csv.toString().getBytes(StandardCharsets.UTF_8);
    }

    private String sanitizePii(String input) {
        if (input == null || input.isEmpty()) {
            return "";
        }
        return piiScannerService.filterLlmOutput(input).safeOutput();
    }

    private String formatMetadataReadable(Map<String, Object> metadata) {
        if (metadata == null || metadata.isEmpty()) {
            return "";
        }
        List<String> parts = new ArrayList<>();
        for (Map.Entry<String, Object> entry : metadata.entrySet()) {
            String key = entry.getKey();
            Object val = entry.getValue();
            if (val != null) {
                parts.add(key + ": " + val);
            }
        }
        if (parts.isEmpty()) {
            return "";
        }
        return String.join(" | ", parts);
    }

    private String csvCell(String raw) {
        if (raw == null) {
            return "";
        }
        // Chống CSV Formula Injection (=, +, -, @) khi mở bằng Excel
        String safe = raw;
        if (!safe.isEmpty()) {
            char first = safe.charAt(0);
            if (first == '=' || first == '+' || first == '-' || first == '@' || first == '\t' || first == '\r') {
                safe = "'" + safe;
            }
        }
        String escaped = safe.replace("\"", "\"\"");
        return "\"" + escaped + "\"";
    }

    private void validateDateRange(AuditLogQueryFilter filter) {
        if (filter != null && filter.from() != null && filter.to() != null && filter.from().isAfter(filter.to())) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "BAD_REQUEST",
                    "Thời điểm bắt đầu (from) phải nhỏ hơn hoặc bằng thời điểm kết thúc (to)."
            );
        }
    }

    private UUID requireOrgId(UserPrincipal principal) {
        if (principal.isSystemAdmin() || principal.orgId() == null) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "AUTH_FORBIDDEN",
                    "Tài khoản quản trị nền tảng không được tra cứu nhật ký nội bộ công ty."
            );
        }
        return principal.orgId();
    }
}
