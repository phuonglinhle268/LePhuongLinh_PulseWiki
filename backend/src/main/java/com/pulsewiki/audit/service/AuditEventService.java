package com.pulsewiki.audit.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Dịch vụ ghi Nhật ký Kiểm toán chỉ thêm mới — bất biến (Append-only Audit Log — M7 / BR-M7-01).
 *
 * <p>Quy tắc bảo mật tuyệt đối (AGENTS.md Rule 3 & AT-10):
 * 1. Không cung cấp bất kỳ phương thức sửa (UPDATE) hay xóa (DELETE) bản ghi audit_logs nào.
 * 2. Tự động kiểm duyệt & làm sạch toàn bộ metadata trước khi ghi PostgreSQL:
 *    - Thay thế giá trị của mọi khóa nhạy cảm (password, token, secret, rawContent, cccd, salary...) bằng "[REDACTED]".
 *    - Chạy PiiScannerService.filterLlmOutput(...) trên mọi chuỗi văn bản để bảo đảm 0% raw PII lọt vào bảng log.
 */
@Service
public class AuditEventService {

    private static final Logger log = LoggerFactory.getLogger(AuditEventService.class);
    private static final String REDACTED_PLACEHOLDER = "[REDACTED]";

    // Danh sách từ khóa nhạy cảm trong tên key JSON bắt buộc phải che mờ toàn bộ giá trị
    private static final Set<String> SENSITIVE_KEY_TOKENS = Set.of(
            "password",
            "passwd",
            "secret",
            "token",
            "authorization",
            "rawcontent",
            "contentmarkdown",
            "cccd",
            "cmnd",
            "bankaccount",
            "salary",
            "payslip",
            "phone"
    );

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;
    private final PiiScannerService piiScannerService;

    public AuditEventService(
            JdbcTemplate jdbcTemplate,
            ObjectMapper objectMapper,
            PiiScannerService piiScannerService
    ) {
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
        this.piiScannerService = piiScannerService;
    }

    /**
     * Ghi nhận 1 sự kiện bảo mật/nghiệp vụ bất biến vào bảng audit_logs (đã làm sạch 100% PII & bí mật).
     *
     * @param orgId mã công ty (có thể null với hành động cấp nền tảng của SYSTEM_ADMIN)
     * @param actorId mã tài khoản thực hiện hành động
     * @param action mã hành động chuẩn UPPER_SNAKE_CASE (VD: LOGIN, LOGIN_LOCKED, DEACTIVATE_USER)
     * @param targetType loại thực thể bị tác động (VD: USER, DEPARTMENT, ORGANIZATION, DOCUMENT)
     * @param targetId mã thực thể bị tác động
     * @param metadata dữ liệu ngữ cảnh bổ sung (sẽ tự động được lọc sạch PII trước khi lưu)
     */
    public void record(
            UUID orgId,
            UUID actorId,
            String action,
            String targetType,
            UUID targetId,
            Map<String, Object> metadata
    ) {
        Map<String, Object> sanitizedMetadata = sanitizeMap(metadata == null ? Collections.emptyMap() : metadata);
        String metadataJson = toJson(sanitizedMetadata);
        jdbcTemplate.update(
                "INSERT INTO audit_logs (org_id, actor_id, action, target_type, target_id, metadata_jsonb) " +
                        "VALUES (?, ?, ?, ?, ?, CAST(? AS jsonb))",
                orgId,
                actorId,
                action,
                targetType,
                targetId,
                metadataJson
        );
    }

    /** Làm sạch đệ quy toàn bộ cặp key-value trong Map metadata để bảo đảm 0 raw PII / 0 secret. */
    private Map<String, Object> sanitizeMap(Map<?, ?> source) {
        Map<String, Object> clean = new LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : source.entrySet()) {
            if (entry.getKey() == null) {
                continue;
            }
            String key = String.valueOf(entry.getKey());
            if (isSensitiveKey(key)) {
                clean.put(key, REDACTED_PLACEHOLDER);
            } else {
                clean.put(key, sanitizeValue(entry.getValue()));
            }
        }
        return clean;
    }

    /** Làm sạch đệ quy từng giá trị (chuỗi, Map lồng nhau, hoặc danh sách). */
    private Object sanitizeValue(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof String str) {
            return piiScannerService.filterLlmOutput(str).safeOutput();
        }
        if (value instanceof Map<?, ?> nestedMap) {
            return sanitizeMap(nestedMap);
        }
        if (value instanceof Collection<?> collection) {
            List<Object> cleanList = new ArrayList<>(collection.size());
            for (Object item : collection) {
                cleanList.add(sanitizeValue(item));
            }
            return cleanList;
        }
        return value;
    }

    /** Kiểm tra tên key có chứa từ khóa bí mật/nhạy cảm không (không phân biệt chữ hoa/thường & dấu gạch). */
    private boolean isSensitiveKey(String key) {
        String normalized = key.toLowerCase(Locale.ROOT).replace("_", "").replace("-", "");
        for (String token : SENSITIVE_KEY_TOKENS) {
            if (normalized.contains(token)) {
                return true;
            }
        }
        return false;
    }

    private String toJson(Map<String, Object> metadata) {
        try {
            return objectMapper.writeValueAsString(metadata);
        } catch (JsonProcessingException ex) {
            log.warn("Không thể tuần tự hóa metadata cho audit_logs, lưu JSON rỗng.");
            return "{}";
        }
    }
}
