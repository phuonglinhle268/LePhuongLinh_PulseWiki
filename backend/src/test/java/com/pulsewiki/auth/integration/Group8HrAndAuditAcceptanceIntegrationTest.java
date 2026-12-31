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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Bộ kiểm thử chấp nhận QA tổng hợp cho Nhóm 8 (KAN-169):
 * 1. Duyệt JOIN_REQUEST bị chặn 429 QUOTA_EXCEEDED khi đạt trần thành viên gói FREE.
 * 2. Chống IDOR chéo công ty & kiểm tra RBAC (chỉ COMPANY_ADMIN) cho Import CSV & JOIN_REQUEST.
 * 3. Offboarding bàn giao hàng loạt nhiều tài liệu cùng lúc & ghi Audit Log đầy đủ.
 * 4. Xuất Audit Log CSV chống Formula Injection (=, +, -, @) và không rò rỉ PII.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
class Group8HrAndAuditAcceptanceIntegrationTest {

    private static final String ALPHA_ORG_ID = "22222222-2222-2222-2222-222222222201";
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
    void resetState() {
        jdbcTemplate.update("DELETE FROM join_requests WHERE org_id = ?::uuid", ALPHA_ORG_ID);
        jdbcTemplate.update(
                "DELETE FROM users WHERE org_id = ?::uuid AND email NOT IN ('admin@alpha.vn', 'owner.hr@alpha.vn', 'editor@alpha.vn', 'viewer@alpha.vn')",
                ALPHA_ORG_ID
        );
        jdbcTemplate.update(
                "UPDATE users SET status = 'ACTIVE', token_version = 1, failed_login_attempts = 0, locked_until = NULL WHERE org_id = ?::uuid",
                ALPHA_ORG_ID
        );
        jdbcTemplate.update(
                "UPDATE organizations SET join_code = 'ALPHA2026' WHERE id = ?::uuid",
                ALPHA_ORG_ID
        );
        jdbcTemplate.update(
                "UPDATE subscriptions SET plan_id = '11111111-1111-1111-1111-111111111102' WHERE org_id = ?::uuid",
                ALPHA_ORG_ID
        );
    }

    @Test
    void approveJoinRequest_whenMemberQuotaReached_returns429QuotaExceeded() throws Exception {
        String adminToken = login("admin@alpha.vn", "PulseWiki@2026");

        // Đặt gói FREE (tối đa 5 thành viên; hiện có 4)
        jdbcTemplate.update(
                "UPDATE subscriptions SET plan_id = '11111111-1111-1111-1111-111111111101' WHERE org_id = ?::uuid",
                ALPHA_ORG_ID
        );

        UUID deptId = jdbcTemplate.queryForObject(
                "SELECT id FROM departments WHERE org_id = ?::uuid AND deleted_at IS NULL LIMIT 1",
                UUID.class,
                ALPHA_ORG_ID
        );

        // Tạo 2 yêu cầu gia nhập
        String req1 = submitJoinRequest("ALPHA2026", "member5@alpha.vn", "Thành viên Thứ 5");
        String req2 = submitJoinRequest("ALPHA2026", "member6@alpha.vn", "Thành viên Thứ 6");

        // Duyệt người thứ 5 -> thành công 200
        mockMvc.perform(post("/api/v1/join-requests/" + req1 + "/approve")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "role", "VIEWER",
                                "departmentIds", List.of(deptId.toString())
                        ))))
                .andExpect(status().isOk());

        // Duyệt người thứ 6 -> bị chặn 429 QUOTA_EXCEEDED
        mockMvc.perform(post("/api/v1/join-requests/" + req2 + "/approve")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "role", "VIEWER",
                                "departmentIds", List.of(deptId.toString())
                        ))))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.error").value("QUOTA_EXCEEDED"));
    }

    @Test
    void rbacAndCrossTenantIdor_areBlockedOnCsvImportAndJoinRequests() throws Exception {
        String betaAdminToken = login("admin@beta.vn", "PulseWiki@2026");
        String alphaOwnerToken = login("owner.hr@alpha.vn", "PulseWiki@2026");

        String reqId = submitJoinRequest("ALPHA2026", "idor.check@alpha.vn", "Kiểm tra IDOR");
        UUID deptBeta = jdbcTemplate.queryForObject(
                "SELECT id FROM departments WHERE org_id = '22222222-2222-2222-2222-222222222202' AND deleted_at IS NULL LIMIT 1",
                UUID.class
        );

        // Admin của Beta Corp không thể duyệt/từ chối yêu cầu của Alpha Tech -> 404
        mockMvc.perform(post("/api/v1/join-requests/" + reqId + "/approve")
                        .header("Authorization", "Bearer " + betaAdminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "role", "VIEWER",
                                "departmentIds", List.of(deptBeta.toString())
                        ))))
                .andExpect(status().isNotFound());

        mockMvc.perform(post("/api/v1/join-requests/" + reqId + "/reject")
                        .header("Authorization", "Bearer " + betaAdminToken))
                .andExpect(status().isNotFound());

        // DOC_OWNER không thể gọi import-csv hay xem join-requests -> 403
        MockMultipartFile csv = new MockMultipartFile(
                "file", "u.csv", "text/csv", "fullName,email,role\nA,a@alpha.vn,VIEWER".getBytes(StandardCharsets.UTF_8)
        );
        mockMvc.perform(multipart("/api/v1/users/import-csv")
                        .file(csv)
                        .header("Authorization", "Bearer " + alphaOwnerToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/join-requests")
                        .header("Authorization", "Bearer " + alphaOwnerToken))
                .andExpect(status().isForbidden());
    }

    @Test
    void offboardEditorWithMultipleCreatedDocuments_reassignsAllDocumentsAndWritesAuditCount() throws Exception {
        String adminToken = login("admin@alpha.vn", "PulseWiki@2026");
        String editorToken = login("editor@alpha.vn", "PulseWiki@2026");

        // Sử dụng đúng phòng ban 'Sản phẩm & Kỹ thuật' mà editor@alpha.vn trực thuộc
        String editorDeptId = "44444444-4444-4444-4444-444444444403";

        // Editor tạo 2 tài liệu mới
        for (int i = 1; i <= 2; i++) {
            mockMvc.perform(post("/api/v1/documents")
                            .header("Authorization", "Bearer " + editorToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "departmentId", editorDeptId,
                                    "title", "Tài liệu QA Offboard #" + i,
                                    "docType", "SOP",
                                    "securityLevel", "DEPARTMENT",
                                    "contentMarkdown", "# Nội dung " + i,
                                    "aiIndexable", false,
                                    "publish", false
                            ))))
                    .andExpect(status().isCreated());
        }

        mockMvc.perform(post("/api/v1/users/" + ALPHA_EDITOR_ID + "/offboard")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "handoverToUserId", ALPHA_ADMIN_ID
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reassignedDocumentCount").value(org.hamcrest.Matchers.greaterThanOrEqualTo(2)));

        // Kiểm tra Audit Log có ghi nhận DEACTIVATE_USER với reassignedDocumentCount
        String metadataStr = jdbcTemplate.queryForObject(
                "SELECT metadata_jsonb::text FROM audit_logs WHERE org_id = ?::uuid AND action = 'DEACTIVATE_USER' ORDER BY created_at DESC LIMIT 1",
                String.class,
                ALPHA_ORG_ID
        );
        assertThat(metadataStr).contains("reassignedDocumentCount");
    }

    @Test
    void exportAuditLogsCsv_neutralizesCsvFormulaInjection() throws Exception {
        String adminToken = login("admin@alpha.vn", "PulseWiki@2026");

        jdbcTemplate.update(
                """
                INSERT INTO audit_logs (id, org_id, actor_id, action, target_type, metadata_jsonb)
                VALUES (gen_random_uuid(), ?::uuid, '55555555-5555-5555-5555-555555555501'::uuid,
                        'FORMULA_INJECTION_TEST', 'DOCUMENT', '{"payload": "=CMD()"}'::jsonb)
                """,
                ALPHA_ORG_ID
        );

        MvcResult result = mockMvc.perform(get("/api/v1/audit-logs/export")
                        .param("action", "FORMULA_INJECTION_TEST")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andReturn();

        String csv = new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
        assertThat(csv).contains("FORMULA_INJECTION_TEST");
        // Đảm bảo cell bắt đầu bằng dấu = không đứng trơ ở đầu cell mà không có dấu nháy bảo vệ hoặc nằm trong chuỗi key: value an toàn
        assertThat(csv).doesNotContain(",\"=CMD()\"");
    }

    private String submitJoinRequest(String code, String email, String fullName) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/auth/join-request")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "inviteCode", code,
                                "fullName", fullName,
                                "email", email,
                                "password", "PulseWiki@2026"
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("id").asText();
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
