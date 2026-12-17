package com.pulsewiki.document.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pulsewiki.document.dto.response.StoredFileResult;
import com.pulsewiki.document.service.FileStorageService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Kiểm thử tích hợp cho tải file gốc có kiểm tra quyền & gắn cờ báo lỗi tài liệu (KAN-26).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
class DocumentFileAndFlagIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>(
            DockerImageName.parse("pgvector/pgvector:pg16").asCompatibleSubstituteFor("postgres")
    );

    private static final UUID ORG_ALPHA = UUID.fromString("22222222-2222-2222-2222-222222222201");
    private static final String DEPT_HR_ALPHA = "44444444-4444-4444-4444-444444444401";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private FileStorageService fileStorageService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void downloadOriginalFile_shouldEnforceOrgAndSecurityLevelPermissions_andServeCurrentAndSupersededFiles() throws Exception {
        String ownerToken = login("owner.hr@alpha.vn");
        String viewerToken = login("viewer@alpha.vn");
        String betaAdminToken = login("admin@beta.vn");

        // 1. Lưu file PDF thật xuống FileStorageService và gắn vào tài liệu RESTRICTED của phòng HR
        byte[] pdfBytes = "%PDF-1.7\nTài liệu mật HR\n%%EOF".getBytes(StandardCharsets.UTF_8);
        StoredFileResult stored = fileStorageService.store(ORG_ALPHA, "luong-thuong.pdf", pdfBytes);

        String createDocBody = """
                {
                  "departmentId": "%s",
                  "title": "Tài liệu Lương Thưởng Mật",
                  "contentMarkdown": "Tóm tắt nội bộ",
                  "docType": "POLICY",
                  "securityLevel": "RESTRICTED",
                  "aiIndexable": false,
                  "publish": true
                }
                """.formatted(DEPT_HR_ALPHA);

        MvcResult createRes = mockMvc.perform(post("/api/v1/documents")
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createDocBody))
                .andExpect(status().isCreated())
                .andReturn();

        JsonNode docJson = objectMapper.readTree(createRes.getResponse().getContentAsString());
        String docId = docJson.get("id").asText();
        String versionId = docJson.get("currentVersionId").asText();

        // Gắn file_storage_key vào phiên bản v1.0
        jdbcTemplate.update(
                "UPDATE document_versions SET file_storage_key = ? WHERE id = ?",
                stored.storageKey(), UUID.fromString(versionId)
        );

        // 2. Owner tải file gốc -> 200 OK, đúng Content-Type & nội dung byte gốc
        mockMvc.perform(get("/api/v1/documents/" + docId + "/file")
                        .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PDF))
                .andExpect(content().bytes(pdfBytes));

        // Tải theo versionId cụ thể (hỗ trợ cả bản SUPERSEDED) -> 200 OK
        mockMvc.perform(get("/api/v1/documents/" + docId + "/versions/" + versionId + "/file")
                        .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(content().bytes(pdfBytes));

        // 3. Viewer chưa được chia sẻ ACL -> 403 AUTH_FORBIDDEN
        mockMvc.perform(get("/api/v1/documents/" + docId + "/file")
                        .header("Authorization", "Bearer " + viewerToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("AUTH_FORBIDDEN"));

        // 4. Tenant khác (Beta Corp) -> 404 RESOURCE_NOT_FOUND (chống IDOR)
        mockMvc.perform(get("/api/v1/documents/" + docId + "/file")
                        .header("Authorization", "Bearer " + betaAdminToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("RESOURCE_NOT_FOUND"));

        fileStorageService.deleteIfExists(stored.storageKey());
    }

    @Test
    void flagDocument_shouldTransitionStatusToNeedsReviewAndNotifyOwner() throws Exception {
        String ownerToken = login("owner.hr@alpha.vn");
        String viewerToken = login("viewer@alpha.vn");
        String betaAdminToken = login("admin@beta.vn");

        // 1. Tạo tài liệu PUBLIC_ORG đã xuất bản (VERIFIED)
        String createBody = """
                {
                  "departmentId": "%s",
                  "title": "Chính sách Hỗ trợ Chi phí Đào tạo",
                  "contentMarkdown": "Hỗ trợ tối đa 5.000.000 VNĐ/năm.",
                  "docType": "POLICY",
                  "securityLevel": "PUBLIC_ORG",
                  "aiIndexable": true,
                  "publish": true
                }
                """.formatted(DEPT_HR_ALPHA);

        MvcResult createdRes = mockMvc.perform(post("/api/v1/documents")
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody))
                .andExpect(status().isCreated())
                .andReturn();

        UUID docId = UUID.fromString(
                objectMapper.readTree(createdRes.getResponse().getContentAsString()).get("id").asText()
        );

        // 2. Viewer đọc được tài liệu -> được phép gắn cờ báo lỗi/lỗi thời
        String flagBody = """
                {
                  "flagType": "OUTDATED",
                  "reason": "Mức hỗ trợ đào tạo đã tăng lên 8 triệu từ quý 4/2026."
                }
                """;

        mockMvc.perform(post("/api/v1/documents/" + docId + "/flag")
                        .header("Authorization", "Bearer " + viewerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(flagBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.documentId").value(docId.toString()))
                .andExpect(jsonPath("$.status").value("NEEDS_REVIEW"))
                .andExpect(jsonPath("$.flagType").value("OUTDATED"));

        // Kiểm tra thông báo đã được tạo cho chủ tài liệu trong bảng notifications
        Integer notifCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM notifications WHERE target_id = ? AND type = 'DOCUMENT_FLAGGED'",
                Integer.class,
                docId
        );
        assertThat(notifCount).isEqualTo(1);

        // 3. Tenant khác không được phép gắn cờ tài liệu của Alpha Tech -> 404
        mockMvc.perform(post("/api/v1/documents/" + docId + "/flag")
                        .header("Authorization", "Bearer " + betaAdminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(flagBody))
                .andExpect(status().isNotFound());
    }

    private String login(String email) throws Exception {
        String body = "{\"email\":\"" + email + "\",\"password\":\"PulseWiki@2026\"}";
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("accessToken").asText();
    }
}
