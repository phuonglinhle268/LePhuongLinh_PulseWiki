package com.pulsewiki.audit.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pulsewiki.audit.dto.request.AuditLogQueryFilter;
import com.pulsewiki.audit.dto.response.AuditLogResponse;
import com.pulsewiki.audit.repository.AuditLogQueryRepository;
import com.pulsewiki.auth.model.enums.Role;
import com.pulsewiki.auth.security.UserPrincipal;
import com.pulsewiki.common.dto.response.PagedResponse;
import com.pulsewiki.common.exception.ApiException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Bộ kiểm thử đơn vị (TDD) cho AuditEventService (tự động loại bỏ raw PII/bí mật)
 * và AuditLogService tra cứu phân trang theo quyền (KAN-20 / UC-21 / BR-M7-01).
 */
@ExtendWith(MockitoExtension.class)
class AuditServiceTest {

    @Mock
    private JdbcTemplate jdbcTemplate;

    @Mock
    private AuditLogQueryRepository auditLogQueryRepository;

    private AuditEventService auditEventService;
    private AuditLogService auditLogService;

    private UUID orgId;
    private UUID adminId;

    @BeforeEach
    void setUp() {
        PiiScannerService piiScannerService = new PiiScannerService();
        ObjectMapper objectMapper = new ObjectMapper();
        auditEventService = new AuditEventService(jdbcTemplate, objectMapper, piiScannerService);
        auditLogService = new AuditLogService(auditLogQueryRepository);

        orgId = UUID.fromString("22222222-2222-2222-2222-222222222201");
        adminId = UUID.fromString("55555555-5555-5555-5555-555555555501");
    }

    @Test
    void record_shouldStripSecretKeysAndMaskPiiInMetadataBeforeSavingToDb() {
        // Giả lập một caller vô tình truyền mật khẩu, token và chuỗi chứa CCCD/SĐT/STK vào metadata
        Map<String, Object> unsafeMetadata = new LinkedHashMap<>();
        unsafeMetadata.put("role", "COMPANY_ADMIN");
        unsafeMetadata.put("password", "SecretPass@2026");
        unsafeMetadata.put("accessToken", "eyJhbGciOiJIUzI1NiJ9.secret.sig");
        unsafeMetadata.put("rawContent", "Nội dung tài liệu mật không được lưu");
        unsafeMetadata.put("note", "Nhân sự CCCD: 079201012345, SĐT 0912.345.678, Vietcombank: 1023456789012");
        unsafeMetadata.put("nested", Map.of("email", "personal99@gmail.com", "safeCount", 3));

        auditEventService.record(orgId, adminId, "PII_DETECTED", "DOCUMENT", UUID.randomUUID(), unsafeMetadata);

        ArgumentCaptor<String> jsonCaptor = ArgumentCaptor.forClass(String.class);
        verify(jdbcTemplate).update(
                anyString(),
                eq(orgId),
                eq(adminId),
                eq("PII_DETECTED"),
                eq("DOCUMENT"),
                any(),
                jsonCaptor.capture()
        );

        String savedJson = jsonCaptor.getValue();
        // Các trường an toàn vẫn được giữ nguyên
        assertThat(savedJson).contains("COMPANY_ADMIN").contains("safeCount");
        // Tuyệt đối không được lọt bất kỳ mật khẩu, token, nội dung thô hay PII nào vào DB
        assertThat(savedJson)
                .doesNotContain("SecretPass@2026")
                .doesNotContain("eyJhbGciOiJIUzI1NiJ9")
                .doesNotContain("Nội dung tài liệu mật")
                .doesNotContain("079201012345")
                .doesNotContain("0912.345.678")
                .doesNotContain("1023456789012")
                .doesNotContain("personal99@gmail.com")
                .contains("[REDACTED]")
                .contains("[REDACTED_CCCD]")
                .contains("[REDACTED_PHONE]")
                .contains("[REDACTED_BANK]");
    }

    @Test
    void queryLogs_shouldClampPageAndSizeAndEnforceOrgIdFromPrincipal() {
        UserPrincipal admin = new UserPrincipal(
                adminId, orgId, "admin@alpha.vn", "Nguyễn Minh Quân",
                Role.COMPANY_ADMIN, 1, Set.of()
        );
        AuditLogResponse sample = new AuditLogResponse(
                UUID.randomUUID(), orgId, adminId, "admin@alpha.vn", "Nguyễn Minh Quân",
                "LOGIN", "USER", adminId, Map.of("role", "COMPANY_ADMIN"), Instant.now()
        );

        when(auditLogQueryRepository.findLogs(eq(orgId), eq(admin), any(), eq(0), eq(100)))
                .thenReturn(new PagedResponse<>(List.of(sample), 0, 100, 1, 1));

        // Truyền page âm (-2) và size vượt trần (500) -> tự động chuẩn hóa về page = 0, size = 100 theo API_CONTRACT.md
        PagedResponse<AuditLogResponse> result = auditLogService.queryLogs(
                admin,
                new AuditLogQueryFilter(null, null, null, null, null, null, -2, 500)
        );

        assertThat(result.page()).isZero();
        assertThat(result.size()).isEqualTo(100);
        assertThat(result.items()).hasSize(1);
        verify(auditLogQueryRepository).findLogs(eq(orgId), eq(admin), any(), eq(0), eq(100));
    }

    @Test
    void queryLogs_shouldRejectSystemAdminWith403Forbidden() {
        UserPrincipal sysAdmin = new UserPrincipal(
                UUID.randomUUID(), null, "sys@pulsewiki.io", "Quản trị Nền tảng",
                Role.SYSTEM_ADMIN, 1, Set.of()
        );

        assertThatThrownBy(() -> auditLogService.queryLogs(
                sysAdmin,
                new AuditLogQueryFilter(null, null, null, null, null, null, 0, 20)
        ))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException apiEx = (ApiException) ex;
                    assertThat(apiEx.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(apiEx.getErrorCode()).isEqualTo("AUTH_FORBIDDEN");
                });
    }
}
