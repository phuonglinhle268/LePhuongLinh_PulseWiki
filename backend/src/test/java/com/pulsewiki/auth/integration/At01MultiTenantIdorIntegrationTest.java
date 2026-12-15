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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * KAN-18 — Subtask 1 (AT-01 / BR-SEC-01): Bộ kiểm thử tích hợp cô lập đa tổ chức & chống IDOR.
 *
 * <p>Chạy trực tiếp trên PostgreSQL 16 + pgvector (Testcontainers) để chứng minh:
 * 1. Backend bỏ qua hoàn toàn orgId giả mạo từ client (query param, header, JSON body).
 * 2. Thao tác IDOR chéo công ty luôn trả 404 RESOURCE_NOT_FOUND (không lộ sự tồn tại tài nguyên).
 * 3. SYSTEM_ADMIN chỉ xác thực nền tảng, bị chặn tuyệt đối (403) ở mọi API nội bộ công ty.
 * 4. Các vai trò không phải COMPANY_ADMIN bị chặn (403) ở mọi API quản trị công ty.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
class At01MultiTenantIdorIntegrationTest {

    // Định danh cố định từ dữ liệu mẫu Flyway V3 (2 công ty tách biệt: Alpha Tech & Beta Corp)
    private static final String ALPHA_ORG_ID = "22222222-2222-2222-2222-222222222201";
    private static final String BETA_ORG_ID = "22222222-2222-2222-2222-222222222202";
    private static final String BETA_DEPT_ID = "44444444-4444-4444-4444-444444444404";
    private static final String ALPHA_OWNER_ID = "55555555-5555-5555-5555-555555555502";
    private static final String BETA_ADMIN_ID = "55555555-5555-5555-5555-555555555505";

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
        // Đưa trạng thái tài khoản & tổ chức mẫu về sạch trước mỗi kịch bản test
        jdbcTemplate.update(
                "UPDATE users SET failed_login_attempts = 0, locked_until = NULL, status = 'ACTIVE', token_version = 1 " +
                        "WHERE email IN ('admin@alpha.vn', 'owner.hr@alpha.vn', 'editor@alpha.vn', 'viewer@alpha.vn', 'admin@beta.vn')"
        );
        jdbcTemplate.update("UPDATE organizations SET status = 'ACTIVE' WHERE slug IN ('alpha-tech', 'beta-corp')");
        jdbcTemplate.update("DELETE FROM departments WHERE name = 'Spoofed Dept Beta'");
        jdbcTemplate.update("DELETE FROM users WHERE email IN ('sysadmin@pulsewiki.io', 'idor.victim@alpha.vn')");
    }

    @Test
    void at01_clientSpoofedOrgIdInQueryHeaderAndBody_shouldBeCompletelyIgnored() throws Exception {
        // Đăng nhập bằng tài khoản Quản trị viên của Beta Corp
        String betaAdminToken = login("admin@beta.vn", "PulseWiki@2026");

        // Thử giả mạo orgId của Alpha Tech qua query param & header khi đọc danh sách phòng ban -> chỉ được trả phòng ban Beta Corp
        mockMvc.perform(get("/api/v1/departments")
                        .param("orgId", ALPHA_ORG_ID)
                        .header("X-Org-Id", ALPHA_ORG_ID)
                        .header("Authorization", "Bearer " + betaAdminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].orgId").value(BETA_ORG_ID));

        // Thử giả mạo orgId của Alpha Tech khi đọc danh sách nhân sự -> chỉ trả nhân sự Beta Corp
        mockMvc.perform(get("/api/v1/users")
                        .param("orgId", ALPHA_ORG_ID)
                        .header("X-Org-Id", ALPHA_ORG_ID)
                        .header("Authorization", "Bearer " + betaAdminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].email").value("admin@beta.vn"));

        // Thử giả mạo orgId của Alpha Tech khi đọc cấu hình công ty -> chỉ trả cấu hình Beta Corp
        mockMvc.perform(get("/api/v1/orgs/settings")
                        .param("orgId", ALPHA_ORG_ID)
                        .header("X-Org-Id", ALPHA_ORG_ID)
                        .header("Authorization", "Bearer " + betaAdminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orgId").value(BETA_ORG_ID))
                .andExpect(jsonPath("$.slug").value("beta-corp"));

        // Thử chèn orgId của Alpha Tech vào JSON body khi tạo phòng ban -> Backend bỏ qua và tạo đúng trong Beta Corp
        mockMvc.perform(post("/api/v1/departments")
                        .header("Authorization", "Bearer " + betaAdminToken)
                        .header("X-Org-Id", ALPHA_ORG_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "orgId", ALPHA_ORG_ID,
                                "name", "Spoofed Dept Beta",
                                "description", "Phải thuộc hoàn toàn về Beta Corp"
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.orgId").value(BETA_ORG_ID));

        // Kiểm chứng trực tiếp DB: Alpha Tech hoàn toàn không bị chèn phòng ban lạ
        Integer alphaSpoofCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM departments WHERE org_id = ?::uuid AND name = 'Spoofed Dept Beta'",
                Integer.class,
                ALPHA_ORG_ID
        );
        assertThat(alphaSpoofCount).isZero();
    }

    @Test
    void at01_crossTenantResourceIdor_shouldAlwaysReturn404WithoutLeakingExistence() throws Exception {
        // Đăng nhập bằng Quản trị viên Alpha Tech và thử tấn công IDOR sang tài nguyên của Beta Corp
        String alphaAdminToken = login("admin@alpha.vn", "PulseWiki@2026");

        // 1. Thử sửa phòng ban của Beta Corp -> bắt buộc trả 404 RESOURCE_NOT_FOUND
        mockMvc.perform(put("/api/v1/departments/" + BETA_DEPT_ID)
                        .header("Authorization", "Bearer " + alphaAdminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("name", "Hacked Beta Dept"))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("RESOURCE_NOT_FOUND"));

        // 2. Thử xóa phòng ban của Beta Corp -> 404
        mockMvc.perform(delete("/api/v1/departments/" + BETA_DEPT_ID)
                        .header("Authorization", "Bearer " + alphaAdminToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("RESOURCE_NOT_FOUND"));

        // 3. Thử vô hiệu hóa tài khoản Admin của Beta Corp -> 404
        mockMvc.perform(patch("/api/v1/users/" + BETA_ADMIN_ID)
                        .header("Authorization", "Bearer " + alphaAdminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("status", "DEACTIVATED"))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("RESOURCE_NOT_FOUND"));

        // 4. Thử tạo nhân sự Alpha nhưng gán chéo vào phòng ban của Beta Corp -> 404
        mockMvc.perform(post("/api/v1/users")
                        .header("Authorization", "Bearer " + alphaAdminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "fullName", "Nguyễn Văn Kiểm Thử",
                                "email", "idor.victim@alpha.vn",
                                "password", "StrongPass@2026",
                                "role", "VIEWER",
                                "departmentIds", List.of(BETA_DEPT_ID)
                        ))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("RESOURCE_NOT_FOUND"));

        // 5. Thử bàn giao tài liệu Alpha cho Admin của Beta Corp khi khóa Doc Owner -> 404
        mockMvc.perform(patch("/api/v1/users/" + ALPHA_OWNER_ID)
                        .header("Authorization", "Bearer " + alphaAdminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "status", "DEACTIVATED",
                                "reassignOwnerId", BETA_ADMIN_ID
                        ))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("RESOURCE_NOT_FOUND"));

        // Xác nhận dữ liệu của Beta Corp không hề bị thay đổi
        String betaDeptName = jdbcTemplate.queryForObject(
                "SELECT name FROM departments WHERE id = ?::uuid AND deleted_at IS NULL",
                String.class,
                BETA_DEPT_ID
        );
        assertThat(betaDeptName).isEqualTo("Vận hành Chung");

        String betaAdminStatus = jdbcTemplate.queryForObject(
                "SELECT status FROM users WHERE id = ?::uuid",
                String.class,
                BETA_ADMIN_ID
        );
        assertThat(betaAdminStatus).isEqualTo("ACTIVE");
    }

    @Test
    void at01_systemAdmin_shouldAuthenticateMeButBeBlockedFromAllOrgInternalEndpoints() throws Exception {
        // Tạo tài khoản SYSTEM_ADMIN cấp nền tảng (org_id = NULL) để kiểm chứng BR-SEC-01
        String encoded = passwordEncoder.encode("SysAdmin@2026");
        jdbcTemplate.update(
                "INSERT INTO users (org_id, email, password_hash, full_name, role, status, token_version) " +
                        "VALUES (NULL, 'sysadmin@pulsewiki.io', ?, 'Quản trị Nền tảng', 'SYSTEM_ADMIN', 'ACTIVE', 1)",
                encoded
        );

        String sysAdminToken = login("sysadmin@pulsewiki.io", "SysAdmin@2026");

        // Hồ sơ bản thân (/me) hoạt động bình thường với orgId = null
        mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + sysAdminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("SYSTEM_ADMIN"))
                .andExpect(jsonPath("$.orgId").isEmpty());

        // Mọi endpoint nội bộ của công ty đều phải chặn SYSTEM_ADMIN với mã 403 AUTH_FORBIDDEN
        mockMvc.perform(get("/api/v1/departments")
                        .header("Authorization", "Bearer " + sysAdminToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("AUTH_FORBIDDEN"));

        mockMvc.perform(post("/api/v1/departments")
                        .header("Authorization", "Bearer " + sysAdminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("name", "Forbidden Dept"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("AUTH_FORBIDDEN"));

        mockMvc.perform(get("/api/v1/users")
                        .header("Authorization", "Bearer " + sysAdminToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("AUTH_FORBIDDEN"));

        mockMvc.perform(get("/api/v1/orgs/settings")
                        .header("Authorization", "Bearer " + sysAdminToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("AUTH_FORBIDDEN"));

        mockMvc.perform(put("/api/v1/orgs/settings")
                        .header("Authorization", "Bearer " + sysAdminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "reviewCycleDays", 90,
                                "piiPolicy", "BLOCK",
                                "ragMinRerankScore", 0.45
                        ))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("AUTH_FORBIDDEN"));
    }

    @Test
    void at01_nonCompanyAdminRoles_shouldBeBlockedFromAdminEndpoints() throws Exception {
        // Kiểm tra cả 3 vai trò VIEWER, EDITOR, DOC_OWNER đều bị chặn 403 trên các API chỉ dành cho COMPANY_ADMIN
        for (String email : List.of("viewer@alpha.vn", "editor@alpha.vn", "owner.hr@alpha.vn")) {
            String token = login(email, "PulseWiki@2026");

            mockMvc.perform(get("/api/v1/users")
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error").value("AUTH_FORBIDDEN"));

            mockMvc.perform(post("/api/v1/departments")
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of("name", "Unauthorized Dept"))))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error").value("AUTH_FORBIDDEN"));

            mockMvc.perform(put("/api/v1/orgs/settings")
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "reviewCycleDays", 60,
                                    "piiPolicy", "BLOCK",
                                    "ragMinRerankScore", 0.50
                            ))))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error").value("AUTH_FORBIDDEN"));
        }
    }

    /** Hỗ trợ đăng nhập nhanh và trích xuất Access Token cho từng kịch bản kiểm thử. */
    private String login(String email, String password) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", email, "password", password))))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode json = objectMapper.readTree(res.getResponse().getContentAsString());
        return json.get("accessToken").asText();
    }
}
