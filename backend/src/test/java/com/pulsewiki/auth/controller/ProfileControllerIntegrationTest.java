package com.pulsewiki.auth.controller;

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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Integration test cho {@link ProfileController} (KAN-161):
 * - Xem và cập nhật hồ sơ cá nhân cho mọi vai trò (bao gồm SYSTEM_ADMIN không có orgId)
 * - Ngăn chặn leo thang quyền qua payload (role, orgId, departmentIds, tokenVersion)
 * - Thu hồi phiên đăng nhập tức thì qua token_version + 1 (BR-CONS-04)
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
class ProfileControllerIntegrationTest {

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
    void resetDemoState() {
        jdbcTemplate.update(
                "UPDATE users SET failed_login_attempts = 0, locked_until = NULL, status = 'ACTIVE', token_version = 1 " +
                        "WHERE email IN ('viewer@alpha.vn', 'admin@alpha.vn')"
        );
        jdbcTemplate.update(
                "UPDATE users SET full_name = 'Alpha Viewer' WHERE email = 'viewer@alpha.vn'"
        );
        // Bảo đảm có tài khoản SYSTEM_ADMIN (org_id = NULL) để kiểm thử hồ sơ cả 5 vai trò
        Integer sysAdminCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM users WHERE email = 'sysadmin@pulsewiki.vn'",
                Integer.class
        );
        if (sysAdminCount == null || sysAdminCount == 0) {
            jdbcTemplate.update(
                    "INSERT INTO users (id, org_id, email, password_hash, full_name, role, status, token_version) " +
                            "VALUES ('11111111-1111-1111-1111-111111111199', NULL, 'sysadmin@pulsewiki.vn', ?, 'System Admin', 'SYSTEM_ADMIN', 'ACTIVE', 1)",
                    passwordEncoder.encode("PulseWiki@2026")
            );
        } else {
            jdbcTemplate.update(
                    "UPDATE users SET failed_login_attempts = 0, locked_until = NULL, status = 'ACTIVE', token_version = 1 " +
                            "WHERE email = 'sysadmin@pulsewiki.vn'"
            );
        }
    }

    @Test
    void getProfile_authenticatedUser_returnsOrgAndDepartments() throws Exception {
        JsonNode tokens = login("viewer@alpha.vn", "PulseWiki@2026");
        String accessToken = tokens.get("accessToken").asText();

        mockMvc.perform(get("/api/v1/profile")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("viewer@alpha.vn"))
                .andExpect(jsonPath("$.orgId").value("22222222-2222-2222-2222-222222222201"))
                .andExpect(jsonPath("$.orgSlug").value("alpha-tech"))
                .andExpect(jsonPath("$.role").value("VIEWER"))
                .andExpect(jsonPath("$.tokenVersion").value(1))
                .andExpect(jsonPath("$.departments").isArray());
    }

    @Test
    void getProfile_unauthenticated_returns401() throws Exception {
        mockMvc.perform(get("/api/v1/profile"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("AUTH_TOKEN_REVOKED"));
    }

    @Test
    void updateProfile_updatesFullNameAndPreventsPrivilegeEscalation() throws Exception {
        JsonNode tokens = login("viewer@alpha.vn", "PulseWiki@2026");
        String accessToken = tokens.get("accessToken").asText();

        // Cố tình gửi kèm role, orgId, tokenVersion, departmentIds để kiểm tra chống leo thang quyền
        String maliciousPayload = objectMapper.writeValueAsString(Map.of(
                "fullName", "  Nguyễn   Minh   Anh  ",
                "role", "SYSTEM_ADMIN",
                "orgId", "22222222-2222-2222-2222-222222222202",
                "tokenVersion", 99,
                "departmentIds", List.of("33333333-3333-3333-3333-333333333399")
        ));

        mockMvc.perform(put("/api/v1/profile")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(maliciousPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Nguyễn Minh Anh"))
                .andExpect(jsonPath("$.role").value("VIEWER"))
                .andExpect(jsonPath("$.orgId").value("22222222-2222-2222-2222-222222222201"))
                .andExpect(jsonPath("$.tokenVersion").value(1));

        // Đọc lại từ GET /api/v1/profile để xác nhận dữ liệu trong DB đã cập nhật và không bị leo thang quyền
        mockMvc.perform(get("/api/v1/profile")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Nguyễn Minh Anh"))
                .andExpect(jsonPath("$.role").value("VIEWER"));

        String dbRole = jdbcTemplate.queryForObject(
                "SELECT role FROM users WHERE email = 'viewer@alpha.vn'",
                String.class
        );
        assertThat(dbRole).isEqualTo("VIEWER");
    }

    @Test
    void updateProfile_invalidFullName_returns400() throws Exception {
        JsonNode tokens = login("viewer@alpha.vn", "PulseWiki@2026");
        String accessToken = tokens.get("accessToken").asText();

        mockMvc.perform(put("/api/v1/profile")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("fullName", "A"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_ERROR"));
    }

    @Test
    void revokeSessions_incrementsTokenVersionAndInvalidatesExistingTokens() throws Exception {
        JsonNode tokens = login("viewer@alpha.vn", "PulseWiki@2026");
        String accessToken = tokens.get("accessToken").asText();
        String refreshToken = tokens.get("refreshToken").asText();

        mockMvc.perform(post("/api/v1/profile/revoke-sessions")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenVersion").value(2));

        // Token cũ lập tức bị từ chối ở filter
        mockMvc.perform(get("/api/v1/profile")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("AUTH_TOKEN_REVOKED"));

        // Refresh token cũ cũng bị từ chối
        mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("refreshToken", refreshToken))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("AUTH_TOKEN_REVOKED"));
    }

    @Test
    void profileEndpoints_workForSystemAdminWithoutOrganization() throws Exception {
        JsonNode tokens = login("sysadmin@pulsewiki.vn", "PulseWiki@2026");
        String accessToken = tokens.get("accessToken").asText();

        mockMvc.perform(get("/api/v1/profile")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("sysadmin@pulsewiki.vn"))
                .andExpect(jsonPath("$.role").value("SYSTEM_ADMIN"))
                .andExpect(jsonPath("$.orgId").doesNotExist());

        mockMvc.perform(put("/api/v1/profile")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("fullName", "PulseWiki Platform Admin"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("PulseWiki Platform Admin"))
                .andExpect(jsonPath("$.role").value("SYSTEM_ADMIN"));
    }

    @Test
    void uploadAndGetAvatar_andUpdateAvatarUrl_workEndToEnd() throws Exception {
        JsonNode tokens = login("viewer@alpha.vn", "PulseWiki@2026");
        String accessToken = tokens.get("accessToken").asText();

        byte[] pngBytes = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00, 0x00, 0x00, 0x0D};
        MockMultipartFile file = new MockMultipartFile("file", "me.png", "image/png", pngBytes);

        MvcResult uploadResult = mockMvc.perform(multipart("/api/v1/profile/avatar")
                        .file(file)
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.avatarUrl").isNotEmpty())
                .andReturn();

        String avatarPath = objectMapper.readTree(uploadResult.getResponse().getContentAsString())
                .get("avatarUrl").asText();

        mockMvc.perform(get(avatarPath))
                .andExpect(status().isOk());

        // Chuyển sang gắn link https://...
        mockMvc.perform(put("/api/v1/profile")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "fullName", "Alpha Viewer",
                                "avatarUrl", "https://example.com/photo.jpg"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.avatarUrl").value("https://example.com/photo.jpg"));
    }

    private JsonNode login(String email, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", email,
                                "password", password
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }
}
