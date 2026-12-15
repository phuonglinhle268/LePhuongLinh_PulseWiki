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

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
class OrgAdminIntegrationTest {

    private static final String ALPHA_HR_DEPT_ID = "44444444-4444-4444-4444-444444444401";
    private static final String ALPHA_TECH_DEPT_ID = "44444444-4444-4444-4444-444444444403";
    private static final String BETA_DEPT_ID = "44444444-4444-4444-4444-444444444404";
    private static final String ALPHA_OWNER_ID = "55555555-5555-5555-5555-555555555502";
    private static final String ALPHA_ADMIN_ID = "55555555-5555-5555-5555-555555555501";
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

    @BeforeEach
    void resetSeedState() {
        jdbcTemplate.update(
                "UPDATE users SET failed_login_attempts = 0, locked_until = NULL, status = 'ACTIVE', token_version = 1 " +
                        "WHERE email IN ('admin@alpha.vn', 'owner.hr@alpha.vn', 'editor@alpha.vn', 'viewer@alpha.vn', 'admin@beta.vn')"
        );
        jdbcTemplate.update("UPDATE users SET role = 'EDITOR' WHERE id = ?::uuid", ALPHA_EDITOR_ID);
        jdbcTemplate.update("UPDATE users SET role = 'DOC_OWNER' WHERE id = ?::uuid", ALPHA_OWNER_ID);
        jdbcTemplate.update(
                "UPDATE documents SET owner_id = ?::uuid WHERE org_id = '22222222-2222-2222-2222-222222222201'::uuid",
                ALPHA_OWNER_ID
        );
        jdbcTemplate.update("DELETE FROM departments WHERE name IN ('Pháp chế', 'Pháp chế & Tuân thủ', 'Marketing Beta', 'Vượt Trần Beta')");
        jdbcTemplate.update("DELETE FROM users WHERE email = 'new.member@alpha.vn'");
    }

    @Test
    void departmentCrud_shouldCreateUpdateBlockDeleteWithActiveDocsAndEnforceCrossTenantIsolation() throws Exception {
        String alphaAdminToken = loginAndGetAccessToken("admin@alpha.vn", "PulseWiki@2026");
        String viewerToken = loginAndGetAccessToken("viewer@alpha.vn", "PulseWiki@2026");

        // Viewer can list own org departments, but cannot create (403 AUTH_FORBIDDEN)
        mockMvc.perform(get("/api/v1/departments")
                        .header("Authorization", "Bearer " + viewerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3));

        mockMvc.perform(post("/api/v1/departments")
                        .header("Authorization", "Bearer " + viewerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("name", "Pháp chế"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("AUTH_FORBIDDEN"));

        // Company Admin creates new department -> 201 Created
        MvcResult created = mockMvc.perform(post("/api/v1/departments")
                        .header("Authorization", "Bearer " + alphaAdminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Pháp chế",
                                "description", "Hợp đồng & pháp lý"
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Pháp chế"))
                .andReturn();

        String newDeptId = objectMapper.readTree(created.getResponse().getContentAsString()).get("id").asText();

        // Update department -> 200 OK
        mockMvc.perform(put("/api/v1/departments/" + newDeptId)
                        .header("Authorization", "Bearer " + alphaAdminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Pháp chế & Tuân thủ",
                                "description", "Cập nhật mô tả"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Pháp chế & Tuân thủ"));

        // Delete empty department -> 204 No Content
        mockMvc.perform(delete("/api/v1/departments/" + newDeptId)
                        .header("Authorization", "Bearer " + alphaAdminToken))
                .andExpect(status().isNoContent());

        // Delete HR department that STILL HAS active documents -> 409 DEPARTMENT_HAS_ACTIVE_DOCS
        mockMvc.perform(delete("/api/v1/departments/" + ALPHA_HR_DEPT_ID)
                        .header("Authorization", "Bearer " + alphaAdminToken))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("DEPARTMENT_HAS_ACTIVE_DOCS"))
                .andExpect(jsonPath("$.details.activeDocumentCount").isNumber());

        // Cross-tenant IDOR: Alpha Admin trying to update/delete Beta Corp's department -> 404 RESOURCE_NOT_FOUND
        mockMvc.perform(delete("/api/v1/departments/" + BETA_DEPT_ID)
                        .header("Authorization", "Bearer " + alphaAdminToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("RESOURCE_NOT_FOUND"));
    }

    @Test
    void departmentCreate_shouldEnforceFreePlanMaxDepartmentsQuota() throws Exception {
        String betaAdminToken = loginAndGetAccessToken("admin@beta.vn", "PulseWiki@2026");

        // Beta Corp is on FREE plan (max_departments = 2), currently has 1 seeded department
        mockMvc.perform(post("/api/v1/departments")
                        .header("Authorization", "Bearer " + betaAdminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("name", "Marketing Beta"))))
                .andExpect(status().isCreated());

        // 3rd department exceeds FREE quota (2) -> 429 QUOTA_EXCEEDED
        mockMvc.perform(post("/api/v1/departments")
                        .header("Authorization", "Bearer " + betaAdminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("name", "Vượt Trần Beta"))))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.error").value("QUOTA_EXCEEDED"))
                .andExpect(jsonPath("$.details.quotaType").value("DEPARTMENTS"));
    }

    @Test
    void userManagement_shouldCreateUserRevokeTokenOnRoleChangeAndRequireReassignOnDocOwnerDeactivate() throws Exception {
        String alphaAdminToken = loginAndGetAccessToken("admin@alpha.vn", "PulseWiki@2026");
        String editorOldToken = loginAndGetAccessToken("editor@alpha.vn", "PulseWiki@2026");
        String ownerOldToken = loginAndGetAccessToken("owner.hr@alpha.vn", "PulseWiki@2026");

        // 1. Create new member inside Alpha Tech
        mockMvc.perform(post("/api/v1/users")
                        .header("Authorization", "Bearer " + alphaAdminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "fullName", "Đặng Hải Nam",
                                "email", "new.member@alpha.vn",
                                "password", "MemberPass@2026",
                                "role", "VIEWER",
                                "departmentIds", List.of(ALPHA_TECH_DEPT_ID)
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value("new.member@alpha.vn"))
                .andExpect(jsonPath("$.role").value("VIEWER"));

        // 2. Reject assigning department from another org (Beta Corp) -> 404 RESOURCE_NOT_FOUND
        mockMvc.perform(patch("/api/v1/users/" + ALPHA_EDITOR_ID)
                        .header("Authorization", "Bearer " + alphaAdminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "departmentIds", List.of(BETA_DEPT_ID)
                        ))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("RESOURCE_NOT_FOUND"));

        // 3. Change editor's role -> token_version bumps -> editor's old JWT immediately gets 401 AUTH_TOKEN_REVOKED
        mockMvc.perform(patch("/api/v1/users/" + ALPHA_EDITOR_ID)
                        .header("Authorization", "Bearer " + alphaAdminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("role", "DOC_OWNER"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("DOC_OWNER"));

        mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + editorOldToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("AUTH_TOKEN_REVOKED"));

        // 4. Deactivate Doc Owner WITHOUT reassignOwnerId -> 400 BAD_REQUEST (no orphan documents!)
        mockMvc.perform(patch("/api/v1/users/" + ALPHA_OWNER_ID)
                        .header("Authorization", "Bearer " + alphaAdminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("status", "DEACTIVATED"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("BAD_REQUEST"))
                .andExpect(jsonPath("$.details.ownedDocumentCount").isNumber());

        // 5. Deactivate Doc Owner WITH reassignOwnerId -> 200 OK, docs reassigned & old JWT revoked immediately (AT-04)
        mockMvc.perform(patch("/api/v1/users/" + ALPHA_OWNER_ID)
                        .header("Authorization", "Bearer " + alphaAdminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "status", "DEACTIVATED",
                                "reassignOwnerId", ALPHA_ADMIN_ID
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DEACTIVATED"));

        mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + ownerOldToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("AUTH_TOKEN_REVOKED"));

        Integer remainingOldOwnerDocs = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM documents WHERE owner_id = ?::uuid AND deleted_at IS NULL",
                Integer.class,
                ALPHA_OWNER_ID
        );
        assertThat(remainingOldOwnerDocs).isZero();
    }

    @Test
    void orgSettings_shouldGetUpdateValidateAndRestrictToCompanyAdmin() throws Exception {
        String alphaAdminToken = loginAndGetAccessToken("admin@alpha.vn", "PulseWiki@2026");
        String viewerToken = loginAndGetAccessToken("viewer@alpha.vn", "PulseWiki@2026");

        // GET current settings
        mockMvc.perform(get("/api/v1/orgs/settings")
                        .header("Authorization", "Bearer " + alphaAdminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reviewCycleDays").value(90))
                .andExpect(jsonPath("$.piiPolicy").value("MASK_BEFORE_AI"))
                .andExpect(jsonPath("$.ragMinRerankScore").value(0.45));

        // Viewer cannot PUT settings -> 403 AUTH_FORBIDDEN
        mockMvc.perform(put("/api/v1/orgs/settings")
                        .header("Authorization", "Bearer " + viewerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "reviewCycleDays", 60,
                                "piiPolicy", "BLOCK",
                                "ragMinRerankScore", 0.50
                        ))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("AUTH_FORBIDDEN"));

        // Invalid ragMinRerankScore > 0.80 -> 400 VALIDATION_ERROR
        mockMvc.perform(put("/api/v1/orgs/settings")
                        .header("Authorization", "Bearer " + alphaAdminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "reviewCycleDays", 60,
                                "piiPolicy", "BLOCK",
                                "ragMinRerankScore", 0.95
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_ERROR"));

        // Valid PUT updates DB settings_jsonb
        mockMvc.perform(put("/api/v1/orgs/settings")
                        .header("Authorization", "Bearer " + alphaAdminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "reviewCycleDays", 45,
                                "piiPolicy", "RESTRICTED_NO_AI",
                                "ragMinRerankScore", 0.60,
                                "allowedEmailDomain", "alpha.vn"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reviewCycleDays").value(45))
                .andExpect(jsonPath("$.piiPolicy").value("RESTRICTED_NO_AI"))
                .andExpect(jsonPath("$.ragMinRerankScore").value(0.60));

        // Re-fetch confirms persisted values
        mockMvc.perform(get("/api/v1/orgs/settings")
                        .header("Authorization", "Bearer " + alphaAdminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reviewCycleDays").value(45))
                .andExpect(jsonPath("$.piiPolicy").value("RESTRICTED_NO_AI"));
    }

    private String loginAndGetAccessToken(String email, String password) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", email, "password", password))))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode json = objectMapper.readTree(res.getResponse().getContentAsString());
        return json.get("accessToken").asText();
    }
}
