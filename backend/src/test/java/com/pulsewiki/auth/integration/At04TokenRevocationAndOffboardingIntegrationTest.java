package com.pulsewiki.auth.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * KAN-18 — Subtask 2 (AT-04 / BR-CONS-04): Bộ kiểm thử tích hợp thu hồi token tức thì & Offboarding.
 *
 * <p>Kiểm chứng trực tiếp trên PostgreSQL 16 + pgvector (Testcontainers):
 * 1. Khóa nhân sự đang làm Doc Owner bắt buộc chỉ định người nhận bàn giao hợp lệ,
 *    chuyển toàn bộ tài liệu (0 tài liệu mồ côi), xóa sạch document_acl cá nhân và thu hồi JWT tức thì.
 * 2. Chỉ đổi phòng ban (giữ nguyên vai trò) cũng tăng token_version và thu hồi cả Access & Refresh Token.
 * 3. Đổi mật khẩu ở 1 phiên sẽ thu hồi ngay mọi phiên đăng nhập song song khác.
 * 4. Tạm ngưng công ty (SUSPENDED) chặn ngay mọi Access/Refresh Token đang sống và lượt đăng nhập mới.
 * 5. Bảo vệ Quản trị viên công ty (COMPANY_ADMIN) hoạt động duy nhất khỏi tự hạ quyền hoặc tự khóa.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
class At04TokenRevocationAndOffboardingIntegrationTest {

    // Định danh cố định từ dữ liệu mẫu Flyway V3 thuộc công ty Alpha Tech
    private static final String ALPHA_ORG_ID = "22222222-2222-2222-2222-222222222201";
    private static final String ALPHA_FIN_DEPT_ID = "44444444-4444-4444-4444-444444444402";
    private static final String ALPHA_TECH_DEPT_ID = "44444444-4444-4444-4444-444444444403";
    private static final String ALPHA_ADMIN_ID = "55555555-5555-5555-5555-555555555501";
    private static final String ALPHA_OWNER_ID = "55555555-5555-5555-5555-555555555502";
    private static final String ALPHA_EDITOR_ID = "55555555-5555-5555-5555-555555555503";
    private static final String ALPHA_VIEWER_ID = "55555555-5555-5555-5555-555555555504";
    private static final String ALPHA_RESTRICTED_DOC_ID = "66666666-6666-6666-6666-666666666604";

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

    @BeforeEach
    void resetState() {
        // Khôi phục dữ liệu mẫu Alpha Tech về trạng thái ban đầu trước mỗi test case
        jdbcTemplate.update(
                "UPDATE users SET failed_login_attempts = 0, locked_until = NULL, status = 'ACTIVE', token_version = 1 " +
                        "WHERE email IN ('admin@alpha.vn', 'owner.hr@alpha.vn', 'editor@alpha.vn', 'viewer@alpha.vn')"
        );
        jdbcTemplate.update("UPDATE users SET role = 'COMPANY_ADMIN' WHERE id = ?::uuid", ALPHA_ADMIN_ID);
        jdbcTemplate.update("UPDATE users SET role = 'DOC_OWNER' WHERE id = ?::uuid", ALPHA_OWNER_ID);
        jdbcTemplate.update("UPDATE users SET role = 'EDITOR' WHERE id = ?::uuid", ALPHA_EDITOR_ID);
        jdbcTemplate.update("UPDATE organizations SET status = 'ACTIVE' WHERE slug = 'alpha-tech'");
        jdbcTemplate.update(
                "UPDATE documents SET owner_id = ?::uuid WHERE org_id = ?::uuid",
                ALPHA_OWNER_ID, ALPHA_ORG_ID
        );
        jdbcTemplate.update("DELETE FROM document_acl WHERE grantee_type = 'USER' AND grantee_id = ?::uuid", ALPHA_OWNER_ID);
        jdbcTemplate.update("DELETE FROM user_departments WHERE user_id = ?::uuid", ALPHA_EDITOR_ID);
        jdbcTemplate.update(
                "INSERT INTO user_departments (user_id, department_id) VALUES (?::uuid, ?::uuid)",
                ALPHA_EDITOR_ID, ALPHA_TECH_DEPT_ID
        );
    }

    @Test
    void at04_offboardingDocOwner_shouldRequireValidReassignOwnerCleanAclsAndRevokeTokensImmediately() throws Exception {
        // Cấp sẵn 1 dòng quyền chia sẻ trực tiếp (document_acl) để kiểm chứng offboarding tự xóa sạch quyền cũ
        jdbcTemplate.update(
                "INSERT INTO document_acl (document_id, grantee_type, grantee_id, permission) " +
                        "VALUES (?::uuid, 'USER', ?::uuid, 'READ')",
                ALPHA_RESTRICTED_DOC_ID, ALPHA_OWNER_ID
        );

        TokenPair adminTokens = loginPair("admin@alpha.vn", "PulseWiki@2026");
        TokenPair ownerTokens = loginPair("owner.hr@alpha.vn", "PulseWiki@2026");

        // Trước khi khóa: JWT của Doc Owner vẫn hoạt động bình thường
        mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + ownerTokens.accessToken()))
                .andExpect(status().isOk());

        // 1. Thử khóa Doc Owner KHÔNG truyền người nhận bàn giao -> bị chặn 400 kèm số lượng tài liệu đang giữ (4)
        mockMvc.perform(patch("/api/v1/users/" + ALPHA_OWNER_ID)
                        .header("Authorization", "Bearer " + adminTokens.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("status", "DEACTIVATED"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("BAD_REQUEST"))
                .andExpect(jsonPath("$.details.ownedDocumentCount").value(4));

        // 2. Thử bàn giao cho VIEWER (không đủ vai trò làm Doc Owner) -> bị chặn 400
        mockMvc.perform(patch("/api/v1/users/" + ALPHA_OWNER_ID)
                        .header("Authorization", "Bearer " + adminTokens.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "status", "DEACTIVATED",
                                "reassignOwnerId", ALPHA_VIEWER_ID
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("BAD_REQUEST"));

        // Do 2 lệnh trên bị chặn nên phiên của Doc Owner vẫn chưa bị ảnh hưởng
        mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + ownerTokens.accessToken()))
                .andExpect(status().isOk());

        // 3. Khóa Doc Owner kèm người nhận bàn giao hợp lệ (COMPANY_ADMIN) -> 200 OK
        mockMvc.perform(patch("/api/v1/users/" + ALPHA_OWNER_ID)
                        .header("Authorization", "Bearer " + adminTokens.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "status", "DEACTIVATED",
                                "reassignOwnerId", ALPHA_ADMIN_ID
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DEACTIVATED"));

        // Xác minh DB: 0 tài liệu mồ côi, toàn bộ 4 tài liệu đã chuyển chủ mới, và 0 dòng ACL còn sót
        Integer remainingOwnerDocs = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM documents WHERE org_id = ?::uuid AND owner_id = ?::uuid AND deleted_at IS NULL",
                Integer.class, ALPHA_ORG_ID, ALPHA_OWNER_ID
        );
        Integer reassignedAdminDocs = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM documents WHERE org_id = ?::uuid AND owner_id = ?::uuid AND deleted_at IS NULL",
                Integer.class, ALPHA_ORG_ID, ALPHA_ADMIN_ID
        );
        Integer remainingUserAcls = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM document_acl WHERE grantee_type = 'USER' AND grantee_id = ?::uuid",
                Integer.class, ALPHA_OWNER_ID
        );
        assertThat(remainingOwnerDocs).isZero();
        assertThat(reassignedAdminDocs).isEqualTo(4);
        assertThat(remainingUserAcls).isZero();

        // Access Token cũ dù còn hạn phải bị từ chối NGAY LẬP TỨC (401 AUTH_TOKEN_REVOKED)
        mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + ownerTokens.accessToken()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("AUTH_TOKEN_REVOKED"));

        mockMvc.perform(get("/api/v1/departments")
                        .header("Authorization", "Bearer " + ownerTokens.accessToken()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("AUTH_TOKEN_REVOKED"));

        // Refresh Token cũ cũng bị thu hồi NGAY LẬP TỨC (401 AUTH_TOKEN_REVOKED)
        mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("refreshToken", ownerTokens.refreshToken()))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("AUTH_TOKEN_REVOKED"));

        // Không thể đăng nhập lại khi tài khoản đang ở trạng thái DEACTIVATED
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "owner.hr@alpha.vn",
                                "password", "PulseWiki@2026"
                        ))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("AUTH_TOKEN_REVOKED"));
    }

    @Test
    void at04_departmentChangeOnly_shouldBumpTokenVersionAndRevokeBothAccessAndRefreshTokens() throws Exception {
        TokenPair adminTokens = loginPair("admin@alpha.vn", "PulseWiki@2026");
        TokenPair editorOldTokens = loginPair("editor@alpha.vn", "PulseWiki@2026");

        // Admin chỉ thay đổi danh sách phòng ban của Editor (giữ nguyên role EDITOR)
        mockMvc.perform(patch("/api/v1/users/" + ALPHA_EDITOR_ID)
                        .header("Authorization", "Bearer " + adminTokens.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "departmentIds", List.of(ALPHA_FIN_DEPT_ID, ALPHA_TECH_DEPT_ID)
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.departmentIds.length()").value(2));

        // Cả Access Token lẫn Refresh Token cũ đều bị thu hồi ngay do token_version tăng +1
        mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + editorOldTokens.accessToken()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("AUTH_TOKEN_REVOKED"));

        mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("refreshToken", editorOldTokens.refreshToken()))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("AUTH_TOKEN_REVOKED"));

        // Đăng nhập lại sẽ nhận token mới mang đủ 2 phòng ban vừa được cập nhật
        TokenPair editorNewTokens = loginPair("editor@alpha.vn", "PulseWiki@2026");
        mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + editorNewTokens.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.departmentIds.length()").value(2));
    }

    @Test
    void at04_passwordChangeOnOneSession_shouldImmediatelyRevokeAllOtherActiveSessions() throws Exception {
        String originalHash = jdbcTemplate.queryForObject(
                "SELECT password_hash FROM users WHERE id = ?::uuid",
                String.class, ALPHA_EDITOR_ID
        );
        try {
            // Giả lập cùng 1 tài khoản đăng nhập trên 2 thiết bị A và B
            TokenPair sessionA = loginPair("editor@alpha.vn", "PulseWiki@2026");
            TokenPair sessionB = loginPair("editor@alpha.vn", "PulseWiki@2026");

            // Thiết bị A đổi mật khẩu -> token_version tăng từ 1 lên 2
            mockMvc.perform(post("/api/v1/auth/change-password")
                            .header("Authorization", "Bearer " + sessionA.accessToken())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "currentPassword", "PulseWiki@2026",
                                    "newPassword", "MultiSessionNew@2027"
                            ))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.tokenVersion").value(2));

            // Cả thiết bị A và thiết bị B đều bị vô hiệu hóa Access & Refresh Token tức thì
            for (TokenPair session : List.of(sessionA, sessionB)) {
                mockMvc.perform(get("/api/v1/auth/me")
                                .header("Authorization", "Bearer " + session.accessToken()))
                        .andExpect(status().isUnauthorized())
                        .andExpect(jsonPath("$.error").value("AUTH_TOKEN_REVOKED"));

                mockMvc.perform(post("/api/v1/auth/refresh")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(Map.of("refreshToken", session.refreshToken()))))
                        .andExpect(status().isUnauthorized())
                        .andExpect(jsonPath("$.error").value("AUTH_TOKEN_REVOKED"));
            }
        } finally {
            // Khôi phục lại mật khẩu mẫu để không ảnh hưởng các test khác
            jdbcTemplate.update(
                    "UPDATE users SET password_hash = ?, token_version = 1 WHERE id = ?::uuid",
                    originalHash != null ? originalHash : passwordEncoder.encode("PulseWiki@2026"),
                    ALPHA_EDITOR_ID
            );
        }
    }

    @Test
    void at04_suspendingOrganization_shouldImmediatelyBlockExistingAccessRefreshAndNewLogins() throws Exception {
        TokenPair viewerTokens = loginPair("viewer@alpha.vn", "PulseWiki@2026");

        // Chuyển trạng thái công ty Alpha Tech sang tạm ngưng (SUSPENDED)
        jdbcTemplate.update("UPDATE organizations SET status = 'SUSPENDED' WHERE slug = 'alpha-tech'");

        // Mọi Access Token cũ, Refresh Token cũ và lượt Login mới đều bị chặn 403 ORG_SUSPENDED
        mockMvc.perform(get("/api/v1/departments")
                        .header("Authorization", "Bearer " + viewerTokens.accessToken()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("ORG_SUSPENDED"));

        mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("refreshToken", viewerTokens.refreshToken()))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("ORG_SUSPENDED"));

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "viewer@alpha.vn",
                                "password", "PulseWiki@2026"
                        ))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("ORG_SUSPENDED"));
    }

    @Test
    void at04_lastActiveCompanyAdmin_shouldBeProtectedFromSelfDemotionAndSelfDeactivation() throws Exception {
        TokenPair adminTokens = loginPair("admin@alpha.vn", "PulseWiki@2026");

        // Quản trị viên duy nhất không được tự hạ vai trò xuống EDITOR
        mockMvc.perform(patch("/api/v1/users/" + ALPHA_ADMIN_ID)
                        .header("Authorization", "Bearer " + adminTokens.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("role", "EDITOR"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("BAD_REQUEST"));

        // Quản trị viên duy nhất không được tự vô hiệu hóa chính mình
        mockMvc.perform(patch("/api/v1/users/" + ALPHA_ADMIN_ID)
                        .header("Authorization", "Bearer " + adminTokens.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("status", "DEACTIVATED"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("BAD_REQUEST"));

        // Phiên làm việc của Admin vẫn nguyên vẹn và hợp lệ
        mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + adminTokens.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("COMPANY_ADMIN"));
    }

    /** Hỗ trợ đăng nhập nhanh và trả về cặp Access Token + Refresh Token. */
    private TokenPair loginPair(String email, String password) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", email, "password", password))))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode json = objectMapper.readTree(res.getResponse().getContentAsString());
        return new TokenPair(json.get("accessToken").asText(), json.get("refreshToken").asText());
    }

    private record TokenPair(String accessToken, String refreshToken) {
    }
}
