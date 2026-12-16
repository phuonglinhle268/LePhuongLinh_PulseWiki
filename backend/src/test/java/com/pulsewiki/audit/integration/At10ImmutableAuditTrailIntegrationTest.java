package com.pulsewiki.audit.integration;

import com.fasterxml.jackson.databind.JsonNode;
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
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * KAN-21 — Bộ kiểm thử nghiệm thu AT-10 (Truy vết Audit Log bất biến & Sạch 100% PII).
 *
 * <p>Kiểm chứng toàn chuỗi nghiệp vụ thật trên PostgreSQL 16 + pgvector:
 * 1. Chuỗi sự kiện bảo mật (sai mật khẩu 5 lần khóa tài khoản, đăng nhập, tạo/xóa phòng ban,
 *    cập nhật chính sách PII, offboarding bàn giao Doc Owner, đổi mật khẩu) đều ghi đủ vào audit_logs.
 * 2. Toàn bộ bảng audit_logs & JSON API tuyệt đối KHÔNG chứa mật khẩu, JWT hay raw PII.
 * 3. Tính bất biến (BR-M7-01): mọi yêu cầu POST/PUT/PATCH/DELETE lên /api/v1/audit-logs đều bị từ chối (405),
 *    đồng thời kiểm chứng cô lập tenant và kiểm tra tham số truy vấn sai định dạng (400).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
class At10ImmutableAuditTrailIntegrationTest {

    private static final String ALPHA_ORG_ID = "22222222-2222-2222-2222-222222222201";
    private static final String ALPHA_ADMIN_ID = "55555555-5555-5555-5555-555555555501";
    private static final String ALPHA_OWNER_ID = "55555555-5555-5555-5555-555555555502";
    private static final String ALPHA_EDITOR_ID = "55555555-5555-5555-5555-555555555503";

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
    private PasswordEncoder passwordEncoder;

    @Autowired
    private AuditEventService auditEventService;

    @BeforeEach
    void resetState() {
        jdbcTemplate.update("DELETE FROM audit_logs");
        jdbcTemplate.update("DELETE FROM departments WHERE name = 'Phòng Kiểm Toán AT10'");
        jdbcTemplate.update(
                "UPDATE users SET failed_login_attempts = 0, locked_until = NULL, status = 'ACTIVE', token_version = 1 " +
                        "WHERE email IN ('admin@alpha.vn', 'owner.hr@alpha.vn', 'editor@alpha.vn', 'viewer@alpha.vn', 'admin@beta.vn')"
        );
        jdbcTemplate.update(
                "UPDATE documents SET owner_id = ?::uuid WHERE org_id = ?::uuid",
                ALPHA_OWNER_ID, ALPHA_ORG_ID
        );
        jdbcTemplate.update(
                "UPDATE organizations SET settings_jsonb = " +
                        "'{\"review_cycle_days\": 90, \"pii_policy\": \"MASK_BEFORE_AI\", \"rag_min_rerank_score\": 0.45}'::jsonb " +
                        "WHERE slug = 'alpha-tech'"
        );
    }

    @Test
    void at10_fullSecurityActionChain_shouldRecordEveryEventWithZeroRawPiiOrSecretsInDb() throws Exception {
        String originalEditorHash = jdbcTemplate.queryForObject(
                "SELECT password_hash FROM users WHERE id = ?::uuid",
                String.class, ALPHA_EDITOR_ID
        );

        try {
            // 1. Nhập sai mật khẩu 5 lần liên tiếp trên viewer@alpha.vn -> 4 LOGIN_FAILED + 1 LOGIN_LOCKED
            for (int i = 1; i <= 4; i++) {
                mockMvc.perform(post("/api/v1/auth/login")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(Map.of(
                                        "email", "viewer@alpha.vn",
                                        "password", "WrongSecretPass!" + i
                                ))))
                        .andExpect(status().isUnauthorized());
            }
            mockMvc.perform(post("/api/v1/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "email", "viewer@alpha.vn",
                                    "password", "WrongSecretPass!5"
                            ))))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error").value("AUTH_ACCOUNT_LOCKED"));

            // 2. Quản trị viên đăng nhập thành công -> LOGIN
            String adminToken = login("admin@alpha.vn", "PulseWiki@2026");

            // 3. Tạo và xóa mềm 1 phòng ban mới -> CREATE_DEPARTMENT & DELETE_DEPARTMENT
            MvcResult deptRes = mockMvc.perform(post("/api/v1/departments")
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "name", "Phòng Kiểm Toán AT10",
                                    "description", "Phòng tạm phục vụ kiểm thử AT-10"
                            ))))
                    .andExpect(status().isCreated())
                    .andReturn();
            String deptId = objectMapper.readTree(deptRes.getResponse().getContentAsString()).get("id").asText();

            mockMvc.perform(delete("/api/v1/departments/" + deptId)
                            .header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isNoContent());

            // 4. Cập nhật chính sách PII công ty -> UPDATE_ORG_SETTINGS
            mockMvc.perform(put("/api/v1/orgs/settings")
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "reviewCycleDays", 60,
                                    "piiPolicy", "BLOCK",
                                    "ragMinRerankScore", 0.55,
                                    "allowedEmailDomain", "alpha.vn"
                            ))))
                    .andExpect(status().isOk());

            // 5. Khóa tài khoản Doc Owner kèm bàn giao -> DEACTIVATE_USER
            mockMvc.perform(patch("/api/v1/users/" + ALPHA_OWNER_ID)
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "status", "DEACTIVATED",
                                    "reassignOwnerId", ALPHA_ADMIN_ID
                            ))))
                    .andExpect(status().isOk());

            // 6. Editor đăng nhập và đổi mật khẩu -> CHANGE_PASSWORD
            String editorToken = login("editor@alpha.vn", "PulseWiki@2026");
            mockMvc.perform(post("/api/v1/auth/change-password")
                            .header("Authorization", "Bearer " + editorToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "currentPassword", "PulseWiki@2026",
                                    "newPassword", "AuditNewSecret@2027"
                            ))))
                    .andExpect(status().isOk());

            // 7. Ghi thử 1 sự kiện có chứa raw CCCD, STK, mật khẩu & JWT -> bắt buộc bị lọc sạch trước khi lưu DB
            auditEventService.record(
                    UUID.fromString(ALPHA_ORG_ID),
                    UUID.fromString(ALPHA_ADMIN_ID),
                    "PII_DETECTED",
                    "DOCUMENT",
                    UUID.randomUUID(),
                    Map.of(
                            "note", "Phát hiện CCCD 079201099111 và Techcombank 19034567891234",
                            "password", "SuperSecretPassword",
                            "accessToken", adminToken
                    )
            );

            // Kiểm chứng qua API GET /api/v1/audit-logs: đủ toàn bộ chuỗi hành động bảo mật
            MvcResult logsRes = mockMvc.perform(get("/api/v1/audit-logs")
                            .header("Authorization", "Bearer " + adminToken)
                            .param("page", "0")
                            .param("size", "50"))
                    .andExpect(status().isOk())
                    .andReturn();

            JsonNode root = objectMapper.readTree(logsRes.getResponse().getContentAsString());
            List<String> recordedActions = new ArrayList<>();
            for (JsonNode item : root.get("items")) {
                recordedActions.add(item.get("action").asText());
            }

            assertThat(recordedActions).contains(
                    "LOGIN_FAILED",
                    "LOGIN_LOCKED",
                    "LOGIN",
                    "CREATE_DEPARTMENT",
                    "DELETE_DEPARTMENT",
                    "UPDATE_ORG_SETTINGS",
                    "DEACTIVATE_USER",
                    "CHANGE_PASSWORD",
                    "PII_DETECTED"
            );

            // Kiểm chứng trực tiếp toàn bộ bảng audit_logs trong PostgreSQL: 0% rò rỉ mật khẩu, JWT hay raw PII
            String allMetadataText = jdbcTemplate.queryForObject(
                    "SELECT COALESCE(string_agg(metadata_jsonb::text, ' '), '') FROM audit_logs",
                    String.class
            );
            assertThat(allMetadataText)
                    .doesNotContain("PulseWiki@2026")
                    .doesNotContain("WrongSecretPass")
                    .doesNotContain("AuditNewSecret@2027")
                    .doesNotContain("SuperSecretPassword")
                    .doesNotContain("eyJ")
                    .doesNotContain("079201099111")
                    .doesNotContain("19034567891234");
        } finally {
            jdbcTemplate.update(
                    "UPDATE users SET password_hash = ?, token_version = 1 WHERE id = ?::uuid",
                    originalEditorHash != null ? originalEditorHash : passwordEncoder.encode("PulseWiki@2026"),
                    ALPHA_EDITOR_ID
            );
        }
    }

    @Test
    void at10_auditLogImmutabilityValidationAndTenantBoundary_shouldHoldStrictly() throws Exception {
        String alphaAdminToken = login("admin@alpha.vn", "PulseWiki@2026");
        String betaAdminToken = login("admin@beta.vn", "PulseWiki@2026");

        // 1. Tính bất biến (BR-M7-01): chặn mọi phương thức ghi/sửa/xóa trên /api/v1/audit-logs -> 405
        mockMvc.perform(post("/api/v1/audit-logs")
                        .header("Authorization", "Bearer " + alphaAdminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isMethodNotAllowed());

        mockMvc.perform(put("/api/v1/audit-logs")
                        .header("Authorization", "Bearer " + alphaAdminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isMethodNotAllowed());

        mockMvc.perform(patch("/api/v1/audit-logs")
                        .header("Authorization", "Bearer " + alphaAdminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isMethodNotAllowed());

        mockMvc.perform(delete("/api/v1/audit-logs")
                        .header("Authorization", "Bearer " + alphaAdminToken))
                .andExpect(status().isMethodNotAllowed());

        // 2. Kiểm tra validate khoảng thời gian (from > to) và tham số UUID sai định dạng -> 400 BAD_REQUEST
        Instant now = Instant.now();
        mockMvc.perform(get("/api/v1/audit-logs")
                        .header("Authorization", "Bearer " + alphaAdminToken)
                        .param("from", now.plusSeconds(60).toString())
                        .param("to", now.minusSeconds(60).toString()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("BAD_REQUEST"));

        mockMvc.perform(get("/api/v1/audit-logs")
                        .header("Authorization", "Bearer " + alphaAdminToken)
                        .param("actorId", "not-a-valid-uuid"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("BAD_REQUEST"));

        // 3. Cô lập đa tổ chức: Beta Admin truyền orgId giả mạo của Alpha Tech vẫn chỉ thấy log Beta Corp
        mockMvc.perform(get("/api/v1/audit-logs")
                        .header("Authorization", "Bearer " + betaAdminToken)
                        .param("orgId", ALPHA_ORG_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].actorEmail").value("admin@beta.vn"));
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
