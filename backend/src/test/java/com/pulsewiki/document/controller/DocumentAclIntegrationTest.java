package com.pulsewiki.document.controller;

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

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Integration test cho Quản lý Chia sẻ ACL ({@code document_acl} — UC-05 / KAN-165):
 * - Cấp quyền đọc/sửa tường minh cho USER & DEPARTMENT trên tài liệu RESTRICTED / DEPARTMENT
 * - Viewer được cấp ACL đọc được và lập tức bị chặn 403 khi thu hồi
 * - Endpoint /api/v1/documents/share-candidates chỉ trả thành viên cùng org_id
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
class DocumentAclIntegrationTest {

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
    void viewerGrantedAclCanReadRestrictedDocument_andIsBlockedAfterRevoke() throws Exception {
        String adminToken = login("admin@alpha.vn", "PulseWiki@2026");
        String viewerToken = login("viewer@alpha.vn", "PulseWiki@2026");

        UUID viewerId = jdbcTemplate.queryForObject(
                "SELECT id FROM users WHERE email = 'viewer@alpha.vn'",
                UUID.class
        );
        UUID deptId = jdbcTemplate.queryForObject(
                "SELECT id FROM departments WHERE org_id = '22222222-2222-2222-2222-222222222201' AND deleted_at IS NULL LIMIT 1",
                UUID.class
        );

        // Tạo tài liệu RESTRICTED (mặc định Viewer không đọc được)
        MvcResult createRes = mockMvc.perform(post("/api/v1/documents")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "departmentId", deptId.toString(),
                                "title", "Tài liệu Mật ACL Test",
                                "docType", "POLICY",
                                "securityLevel", "RESTRICTED",
                                "contentMarkdown", "# Nội dung mật\nChỉ người được chia sẻ mới xem được.",
                                "publish", true
                        ))))
                .andExpect(status().isCreated())
                .andReturn();

        String docId = objectMapper.readTree(createRes.getResponse().getContentAsString())
                .get("id").asText();

        // Trước khi cấp ACL: Viewer bị chặn 403
        mockMvc.perform(get("/api/v1/documents/" + docId)
                        .header("Authorization", "Bearer " + viewerToken))
                .andExpect(status().isForbidden());

        // Viewer không được phép tự cập nhật ACL
        mockMvc.perform(put("/api/v1/documents/" + docId + "/acl")
                        .header("Authorization", "Bearer " + viewerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "entries", List.of(Map.of(
                                        "granteeType", "USER",
                                        "granteeId", viewerId.toString(),
                                        "permission", "READ"
                                ))
                        ))))
                .andExpect(status().isForbidden());

        // Admin cấp READ ACL cho Viewer
        mockMvc.perform(put("/api/v1/documents/" + docId + "/acl")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "entries", List.of(Map.of(
                                        "granteeType", "USER",
                                        "granteeId", viewerId.toString(),
                                        "permission", "READ"
                                ))
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].granteeType").value("USER"))
                .andExpect(jsonPath("$[0].granteeId").value(viewerId.toString()))
                .andExpect(jsonPath("$[0].permission").value("READ"));

        // Sau khi cấp ACL: Viewer đọc được 200 OK
        mockMvc.perform(get("/api/v1/documents/" + docId)
                        .header("Authorization", "Bearer " + viewerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Tài liệu Mật ACL Test"));

        // Thu hồi toàn bộ ACL
        mockMvc.perform(put("/api/v1/documents/" + docId + "/acl")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("entries", List.of()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));

        // Sau khi thu hồi: Viewer bị chặn 403 trở lại
        mockMvc.perform(get("/api/v1/documents/" + docId)
                        .header("Authorization", "Bearer " + viewerToken))
                .andExpect(status().isForbidden());
    }

    @Test
    void listShareCandidates_returnsOnlySameOrgActiveUsers() throws Exception {
        String docOwnerToken = login("owner.hr@alpha.vn", "PulseWiki@2026");

        mockMvc.perform(get("/api/v1/documents/share-candidates")
                        .header("Authorization", "Bearer " + docOwnerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].email", hasItem("viewer@alpha.vn")))
                .andExpect(jsonPath("$[*].email", everyItem(not("admin@beta.vn"))));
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
