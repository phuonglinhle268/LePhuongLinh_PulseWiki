package com.pulsewiki.auth.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
class RegisterWorkspaceIntegrationTest {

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

    @Test
    void registerWorkspace_shouldProvisionOrgDefaultDeptFreePlanAdminAndWorkEndToEnd() throws Exception {
        MvcResult regResult = mockMvc.perform(post("/api/v1/auth/register-workspace")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "fullName", "Trần Minh Đức",
                                "email", "founder@anhduong.vn",
                                "password", "AnhDuong@2026",
                                "workspaceName", "Công ty TNHH Ánh Dương",
                                "workspaceType", "ORGANIZATION"
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.refreshToken").isNotEmpty())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.user.email").value("founder@anhduong.vn"))
                .andExpect(jsonPath("$.user.fullName").value("Trần Minh Đức"))
                .andExpect(jsonPath("$.user.role").value("COMPANY_ADMIN"))
                .andExpect(jsonPath("$.workspace.slug").value("cong-ty-tnhh-anh-duong"))
                .andExpect(jsonPath("$.workspace.planCode").value("FREE"))
                .andExpect(jsonPath("$.workspace.defaultDepartmentName").value("Chung"))
                .andExpect(jsonPath("$.workspace.joinCode").isNotEmpty())
                .andReturn();

        JsonNode body = objectMapper.readTree(regResult.getResponse().getContentAsString());
        String accessToken = body.get("accessToken").asText();
        UUID orgId = UUID.fromString(body.get("workspace").get("id").asText());
        UUID deptId = UUID.fromString(body.get("workspace").get("defaultDepartmentId").asText());
        UUID userId = UUID.fromString(body.get("user").get("id").asText());

        // Verify newly issued JWT works immediately on /api/v1/auth/me
        mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("founder@anhduong.vn"))
                .andExpect(jsonPath("$.orgId").value(orgId.toString()))
                .andExpect(jsonPath("$.role").value("COMPANY_ADMIN"))
                .andExpect(jsonPath("$.departmentIds[0]").value(deptId.toString()));

        // Verify login works with the registered password
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "founder@anhduong.vn",
                                "password", "AnhDuong@2026"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty());

        // Verify DB state: active FREE subscription, default 'Chung' department, user_departments link, audit log
        String planCode = jdbcTemplate.queryForObject(
                "SELECT p.code FROM subscriptions s JOIN plans p ON s.plan_id = p.id WHERE s.org_id = ? AND s.status = 'ACTIVE'",
                String.class,
                orgId
        );
        assertThat(planCode).isEqualTo("FREE");

        String deptName = jdbcTemplate.queryForObject(
                "SELECT name FROM departments WHERE id = ? AND org_id = ?",
                String.class,
                deptId,
                orgId
        );
        assertThat(deptName).isEqualTo("Chung");

        Integer membershipCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM user_departments WHERE user_id = ? AND department_id = ?",
                Integer.class,
                userId,
                deptId
        );
        assertThat(membershipCount).isEqualTo(1);

        Integer auditCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM audit_logs WHERE org_id = ? AND actor_id = ? AND action = 'REGISTER_WORKSPACE' " +
                        "AND metadata_jsonb::text NOT LIKE '%AnhDuong@2026%'",
                Integer.class,
                orgId,
                userId
        );
        assertThat(auditCount).isEqualTo(1);
    }

    @Test
    void registerWorkspace_shouldReturn409Conflict_whenEmailOrSlugAlreadyExists() throws Exception {
        // Duplicate email (existing seeded admin@alpha.vn)
        mockMvc.perform(post("/api/v1/auth/register-workspace")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "fullName", "Duplicate Email",
                                "email", "admin@alpha.vn",
                                "password", "StrongPass@2026",
                                "workspaceName", "Unique Company"
                        ))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("RESOURCE_ALREADY_EXISTS"));

        // Duplicate explicit slug (existing seeded alpha-tech)
        mockMvc.perform(post("/api/v1/auth/register-workspace")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "fullName", "Duplicate Slug",
                                "email", "unique.slug.test@gamma.vn",
                                "password", "StrongPass@2026",
                                "workspaceName", "Alpha Clone",
                                "workspaceSlug", "alpha-tech"
                        ))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("RESOURCE_ALREADY_EXISTS"));
    }

    @Test
    void registerWorkspace_shouldReturn400ValidationError_whenInputInvalid() throws Exception {
        mockMvc.perform(post("/api/v1/auth/register-workspace")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "fullName", "",
                                "email", "not-an-email",
                                "password", "123",
                                "workspaceName", ""
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.details").isArray());
    }

    @Test
    void registerWorkspace_shouldRejectFullNameWithDigitsOrSpecialChars() throws Exception {
        // Contains digits
        mockMvc.perform(post("/api/v1/auth/register-workspace")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "fullName", "Nguyễn Văn 123",
                                "email", "valid.user1@anhduong.vn",
                                "password", "StrongPass@2026",
                                "workspaceName", "Công ty Test 1"
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.details[0].field").value("fullName"));

        // Contains special characters
        mockMvc.perform(post("/api/v1/auth/register-workspace")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "fullName", "Trần @Đức!",
                                "email", "valid.user2@anhduong.vn",
                                "password", "StrongPass@2026",
                                "workspaceName", "Công ty Test 2"
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.details[0].field").value("fullName"));
    }

    @Test
    void registerWorkspace_shouldRejectInvalidEmailAndIncludeFormatExample() throws Exception {
        mockMvc.perform(post("/api/v1/auth/register-workspace")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "fullName", "Nguyễn Minh Quân",
                                "email", "user@domain",
                                "password", "StrongPass@2026",
                                "workspaceName", "Công ty Test Email"
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.details[0].field").value("email"))
                .andExpect(jsonPath("$.details[0].message").value(org.hamcrest.Matchers.containsString("ten@tenmien.com")));
    }
}
