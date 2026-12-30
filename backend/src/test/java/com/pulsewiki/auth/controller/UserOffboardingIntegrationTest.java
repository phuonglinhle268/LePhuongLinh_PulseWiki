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

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Integration test cho API Offboarding bàn giao tài liệu hàng loạt ({@code POST /api/v1/users/{id}/offboard}, KAN-166 / UC-03).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
class UserOffboardingIntegrationTest {

    private static final String ALPHA_ORG_ID = "22222222-2222-2222-2222-222222222201";
    private static final String ALPHA_ADMIN_ID = "55555555-5555-5555-5555-555555555501";
    private static final String ALPHA_OWNER_ID = "55555555-5555-5555-5555-555555555502";
    private static final String ALPHA_VIEWER_ID = "55555555-5555-5555-5555-555555555504";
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

    @BeforeEach
    void resetDemoState() {
        jdbcTemplate.update(
                "UPDATE users SET status = 'ACTIVE', token_version = 1, failed_login_attempts = 0, locked_until = NULL " +
                        "WHERE org_id = ?::uuid",
                ALPHA_ORG_ID
        );
    }

    @Test
    void offboardUserWithOwnedDocuments_withoutHandover_returns400WithDocumentCount() throws Exception {
        String adminToken = login("admin@alpha.vn", "PulseWiki@2026");

        Long ownedBefore = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM documents WHERE org_id = ?::uuid AND owner_id = ?::uuid AND deleted_at IS NULL",
                Long.class,
                ALPHA_ORG_ID,
                ALPHA_OWNER_ID
        );
        assertThat(ownedBefore).isNotNull().isGreaterThan(0L);

        mockMvc.perform(post("/api/v1/users/" + ALPHA_OWNER_ID + "/offboard")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details.ownedDocumentCount").value(ownedBefore));
    }

    @Test
    void offboardUserWithOwnedDocuments_withValidHandover_reassignsDocsRevokesAclAndToken() throws Exception {
        String adminToken = login("admin@alpha.vn", "PulseWiki@2026");
        String ownerToken = login("owner.hr@alpha.vn", "PulseWiki@2026");

        // Cấp 1 ACL tạm cho owner.hr để kiểm tra xóa sạch document_acl khi offboard
        UUID deptId = jdbcTemplate.queryForObject(
                "SELECT id FROM departments WHERE org_id = ?::uuid AND deleted_at IS NULL LIMIT 1",
                UUID.class,
                ALPHA_ORG_ID
        );
        UUID docId = jdbcTemplate.queryForObject(
                "SELECT id FROM documents WHERE org_id = ?::uuid AND owner_id = ?::uuid AND deleted_at IS NULL LIMIT 1",
                UUID.class,
                ALPHA_ORG_ID,
                ALPHA_OWNER_ID
        );
        jdbcTemplate.update(
                "INSERT INTO document_acl (id, document_id, grantee_type, grantee_id, permission) " +
                        "VALUES (gen_random_uuid(), ?::uuid, 'USER', ?::uuid, 'READ') ON CONFLICT DO NOTHING",
                docId.toString(),
                ALPHA_OWNER_ID
        );

        Long expectedDocs = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM documents WHERE org_id = ?::uuid AND owner_id = ?::uuid AND deleted_at IS NULL",
                Long.class,
                ALPHA_ORG_ID,
                ALPHA_OWNER_ID
        );

        mockMvc.perform(post("/api/v1/users/" + ALPHA_OWNER_ID + "/offboard")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "handoverToUserId", ALPHA_ADMIN_ID
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.status").value("DEACTIVATED"))
                .andExpect(jsonPath("$.reassignedDocumentCount").value(expectedDocs));

        // 0 tài liệu còn thuộc về user đã offboard
        Long remainingOwned = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM documents WHERE org_id = ?::uuid AND owner_id = ?::uuid AND deleted_at IS NULL",
                Long.class,
                ALPHA_ORG_ID,
                ALPHA_OWNER_ID
        );
        assertThat(remainingOwned).isZero();

        // 0 ACL cá nhân còn lại
        Long remainingAcl = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM document_acl WHERE grantee_type = 'USER' AND grantee_id = ?::uuid",
                Long.class,
                ALPHA_OWNER_ID
        );
        assertThat(remainingAcl).isZero();

        // Token cũ của owner.hr lập tức bị từ chối 401
        mockMvc.perform(get("/api/v1/profile")
                        .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("AUTH_TOKEN_REVOKED"));

        // Khôi phục lại owner cho các test khác nếu cần
        jdbcTemplate.update(
                "UPDATE documents SET owner_id = ?::uuid WHERE id = ?::uuid",
                ALPHA_OWNER_ID,
                docId.toString()
        );
    }

    @Test
    void offboardUser_rejectsCrossTenantOrViewerHandover() throws Exception {
        String adminToken = login("admin@alpha.vn", "PulseWiki@2026");

        // Cross-tenant handover (Beta Corp admin) -> 404
        mockMvc.perform(post("/api/v1/users/" + ALPHA_OWNER_ID + "/offboard")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "handoverToUserId", BETA_ADMIN_ID
                        ))))
                .andExpect(status().isNotFound());

        // Viewer handover -> 400
        mockMvc.perform(post("/api/v1/users/" + ALPHA_OWNER_ID + "/offboard")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "handoverToUserId", ALPHA_VIEWER_ID
                        ))))
                .andExpect(status().isBadRequest());
    }

    private String login(String email, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", email,
                                "password", password
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
        return body.get("accessToken").asText();
    }
}
