package com.pulsewiki.audit.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pulsewiki.audit.service.AuditEventService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Kiểm thử tích hợp cho bảng audit_logs bất biến và API tra cứu GET /api/v1/audit-logs (KAN-20 / UC-21 / AT-10).
 *
 * <p>Xác minh trên PostgreSQL 16 + pgvector thật:
 * 1. Ghi & tra cứu phân trang kèm bộ lọc (action, actorId, targetType, from/to) và 0 raw PII trong DB.
 * 2. Cô lập tuyệt đối theo org_id; DOC_OWNER chỉ thấy nhật ký thuộc phòng ban phụ trách; VIEWER/EDITOR bị 403.
 * 3. Bất biến (append-only): không cho phép DELETE / sửa log qua API.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
class AuditLogIntegrationTest {

    private static final UUID ALPHA_ORG_ID = UUID.fromString("22222222-2222-2222-2222-222222222201");
    private static final UUID ALPHA_ADMIN_ID = UUID.fromString("55555555-5555-5555-5555-555555555501");
    private static final UUID ALPHA_EDITOR_ID = UUID.fromString("55555555-5555-5555-5555-555555555503");

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>(
            DockerImageName.parse("pgvector/pgvector:pg16").asCompatibleSubstituteFor("postgres")
    );

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private AuditEventService auditEventService;

    @BeforeEach
    void resetAuditLogs() {
        jdbcTemplate.update("DELETE FROM audit_logs");
        jdbcTemplate.update(
                "UPDATE users SET failed_login_attempts = 0, locked_until = NULL, status = 'ACTIVE', token_version = 1 " +
                        "WHERE email IN ('admin@alpha.vn', 'owner.hr@alpha.vn', 'editor@alpha.vn', 'viewer@alpha.vn', 'admin@beta.vn')"
        );
    }

    @Test
    void auditLogs_shouldFilterPaginateAndNeverPersistRawPii() throws Exception {
        Instant before = Instant.now().minusSeconds(5);
        String alphaAdminToken = login("admin@alpha.vn", "PulseWiki@2026");

        // Ghi thêm 1 sự kiện có chứa PII vô tình -> phải tự động che mờ trước khi ghi DB
        UUID fakeDocId = UUID.randomUUID();
        auditEventService.record(
                ALPHA_ORG_ID,
                ALPHA_ADMIN_ID,
                "PII_DETECTED",
                "DOCUMENT",
                fakeDocId,
                Map.of("summary", "Phát hiện CCCD: 079201055566", "password", "LeakMe@123")
        );

        // Tra cứu theo bộ lọc action=PII_DETECTED + targetType=DOCUMENT + khoảng thời gian
        mockMvc.perform(get("/api/v1/audit-logs")
                        .header("Authorization", "Bearer " + alphaAdminToken)
                        .param("action", "PII_DETECTED")
                        .param("targetType", "DOCUMENT")
                        .param("targetId", fakeDocId.toString())
                        .param("from", before.toString())
                        .param("page", "0")
                        .param("size", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(10))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].action").value("PII_DETECTED"))
                .andExpect(jsonPath("$.items[0].actorEmail").value("admin@alpha.vn"))
                .andExpect(jsonPath("$.items[0].metadata.password").value("[REDACTED]"))
                .andExpect(jsonPath("$.items[0].metadata.summary").value(org.hamcrest.Matchers.containsString("[REDACTED_CCCD]")));

        // Kiểm chứng trực tiếp trong PostgreSQL: không tồn tại raw CCCD hay raw password
        Integer leakedRows = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM audit_logs WHERE metadata_jsonb::text LIKE '%079201055566%' OR metadata_jsonb::text LIKE '%LeakMe@123%'",
                Integer.class
        );
        assertThat(leakedRows).isZero();
    }

    @Test
    void auditLogs_shouldIsolateCrossTenantScopeDocOwnerAndBlockViewerEditor() throws Exception {
        // Tạo sự kiện ở Alpha Tech (Editor phòng Sản phẩm) và Beta Corp (Admin Beta)
        String editorToken = login("editor@alpha.vn", "PulseWiki@2026");
        String ownerHrToken = login("owner.hr@alpha.vn", "PulseWiki@2026");
        String viewerToken = login("viewer@alpha.vn", "PulseWiki@2026");
        String betaAdminToken = login("admin@beta.vn", "PulseWiki@2026");

        // 1. Beta Admin chỉ thấy log của Beta Corp (tuyệt đối không thấy log Alpha Tech)
        mockMvc.perform(get("/api/v1/audit-logs")
                        .header("Authorization", "Bearer " + betaAdminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].actorEmail").value("admin@beta.vn"));

        // 2. DOC_OWNER (phòng Nhân sự & Tài chính) không thấy log của Editor thuộc phòng Sản phẩm khác phòng ban
        mockMvc.perform(get("/api/v1/audit-logs")
                        .header("Authorization", "Bearer " + ownerHrToken)
                        .param("actorId", ALPHA_EDITOR_ID.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));

        // Nhưng DOC_OWNER thấy được log của chính mình
        mockMvc.perform(get("/api/v1/audit-logs")
                        .header("Authorization", "Bearer " + ownerHrToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].actorEmail").value("owner.hr@alpha.vn"));

        // 3. VIEWER và EDITOR bị chặn 403 AUTH_FORBIDDEN khi tra cứu Audit Log
        mockMvc.perform(get("/api/v1/audit-logs")
                        .header("Authorization", "Bearer " + viewerToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("AUTH_FORBIDDEN"));

        mockMvc.perform(get("/api/v1/audit-logs")
                        .header("Authorization", "Bearer " + editorToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("AUTH_FORBIDDEN"));
    }

    @Test
    void auditLogs_shouldBeAppendOnlyAndRejectDeleteRequests() throws Exception {
        String alphaAdminToken = login("admin@alpha.vn", "PulseWiki@2026");

        // Không tồn tại API DELETE trên /api/v1/audit-logs (bất biến theo BR-M7-01)
        mockMvc.perform(delete("/api/v1/audit-logs")
                        .header("Authorization", "Bearer " + alphaAdminToken))
                .andExpect(status().isMethodNotAllowed());
    }

    private String login(String email, String password) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", email, "password", password))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("accessToken").asText();
    }
}
