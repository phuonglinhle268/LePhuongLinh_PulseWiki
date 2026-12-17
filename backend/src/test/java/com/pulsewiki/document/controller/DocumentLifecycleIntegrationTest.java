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

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Kiểm thử tích hợp cho vòng đời phiên bản tài liệu (KAN-25 / UC-07 / UC-08 / BR-M2-01):
 * - Nâng cấp phiên bản v1.0 (SUPERSEDED) -> v2.0 (CURRENT) không xóa bản cũ.
 * - Rollback về nội dung v1.0 tạo phiên bản mới v3.0 (CURRENT), giữ nguyên lịch sử v1.0 & v2.0.
 * - Archive / Restore & Soft Delete tự động xóa sạch các bản ghi trong document_chunks.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
class DocumentLifecycleIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>(
            DockerImageName.parse("pgvector/pgvector:pg16").asCompatibleSubstituteFor("postgres")
    );

    private static final String DEPT_HR_ALPHA = "44444444-4444-4444-4444-444444444401";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void versionsAndRollback_shouldPreserveSupersededHistoryAndBumpCurrentVersion() throws Exception {
        String ownerToken = login("owner.hr@alpha.vn");

        // 1. Tạo tài liệu v1.0 (CURRENT)
        String createBody = """
                {
                  "departmentId": "%s",
                  "title": "Quy định Nghỉ phép Năm",
                  "contentMarkdown": "# v1.0\\nMỗi nhân viên có 12 ngày phép năm.",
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

        JsonNode createdJson = objectMapper.readTree(createdRes.getResponse().getContentAsString());
        String docId = createdJson.get("id").asText();
        String v1Id = createdJson.get("currentVersionId").asText();

        // 2. Phát hành phiên bản v2.0 -> v1.0 phải tự chuyển sang SUPERSEDED (không bị xóa)
        String v2Body = """
                {
                  "lockVersion": 0,
                  "contentMarkdown": "# v2.0\\nMỗi nhân viên có 15 ngày phép năm.",
                  "changeNote": "Tăng ngày phép lên 15 ngày",
                  "publish": true
                }
                """;

        mockMvc.perform(post("/api/v1/documents/" + docId + "/versions")
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(v2Body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.versionNumber").value(2))
                .andExpect(jsonPath("$.versionLabel").value("v2.0"))
                .andExpect(jsonPath("$.versionStatus").value("CURRENT"));

        // Kiểm tra lịch sử phiên bản có đủ v2.0 (CURRENT) và v1.0 (SUPERSEDED)
        mockMvc.perform(get("/api/v1/documents/" + docId + "/versions")
                        .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].versionLabel").value("v2.0"))
                .andExpect(jsonPath("$[0].versionStatus").value("CURRENT"))
                .andExpect(jsonPath("$[1].versionLabel").value("v1.0"))
                .andExpect(jsonPath("$[1].versionStatus").value("SUPERSEDED"));

        // 3. Rollback về v1.0 -> sinh bản mới v3.0 (CURRENT) mang nội dung của v1.0, giữ nguyên v1.0 & v2.0
        String rollbackBody = """
                {
                  "targetVersionId": "%s",
                  "changeNote": "Khôi phục chính sách 12 ngày phép"
                }
                """.formatted(v1Id);

        mockMvc.perform(post("/api/v1/documents/" + docId + "/rollback")
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(rollbackBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.versionNumber").value(3))
                .andExpect(jsonPath("$.versionLabel").value("v3.0"))
                .andExpect(jsonPath("$.contentMarkdown").value("# v1.0\nMỗi nhân viên có 12 ngày phép năm."));

        mockMvc.perform(get("/api/v1/documents/" + docId + "/versions")
                        .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].versionStatus").value("CURRENT"))
                .andExpect(jsonPath("$[1].versionStatus").value("SUPERSEDED"))
                .andExpect(jsonPath("$[2].versionStatus").value("SUPERSEDED"));
    }

    @Test
    void archiveRestoreAndSoftDelete_shouldPurgeDocumentChunksAndHideDeletedDocument() throws Exception {
        String ownerToken = login("owner.hr@alpha.vn");

        // 1. Tạo tài liệu mới
        String createBody = """
                {
                  "departmentId": "%s",
                  "title": "Thông báo Lịch Bảo trì Hệ thống",
                  "contentMarkdown": "Hệ thống bảo trì vào Chủ nhật.",
                  "docType": "ANNOUNCEMENT",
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

        JsonNode created = objectMapper.readTree(createdRes.getResponse().getContentAsString());
        UUID docId = UUID.fromString(created.get("id").asText());
        UUID versionId = UUID.fromString(created.get("currentVersionId").asText());

        // Chèn 1 chunk giả lập vào document_chunks để kiểm chứng Archive / Soft Delete xóa sạch chunks
        jdbcTemplate.update(
                "INSERT INTO document_chunks (document_id, version_id, chunk_index, content) VALUES (?, ?, 0, ?)",
                docId, versionId, "Hệ thống bảo trì vào Chủ nhật."
        );
        Integer initialChunks = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM document_chunks WHERE document_id = ?",
                Integer.class,
                docId
        );
        assertThat(initialChunks).isEqualTo(1);

        // 2. Archive -> status = ARCHIVED, indexStatus = SKIPPED, và xóa sạch document_chunks
        mockMvc.perform(post("/api/v1/documents/" + docId + "/archive")
                        .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ARCHIVED"))
                .andExpect(jsonPath("$.indexStatus").value("SKIPPED"));

        Integer afterArchiveChunks = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM document_chunks WHERE document_id = ?",
                Integer.class,
                docId
        );
        assertThat(afterArchiveChunks).isZero();

        // 3. Restore -> quay lại VERIFIED & indexStatus = PENDING
        mockMvc.perform(post("/api/v1/documents/" + docId + "/restore")
                        .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("VERIFIED"))
                .andExpect(jsonPath("$.indexStatus").value("PENDING"));

        // Chèn lại chunk rồi Soft Delete -> phải xóa sạch chunks và ẩn tài liệu (404 khi GET)
        jdbcTemplate.update(
                "INSERT INTO document_chunks (document_id, version_id, chunk_index, content) VALUES (?, ?, 0, ?)",
                docId, versionId, "Hệ thống bảo trì vào Chủ nhật."
        );

        mockMvc.perform(delete("/api/v1/documents/" + docId)
                        .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isNoContent());

        Integer afterDeleteChunks = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM document_chunks WHERE document_id = ?",
                Integer.class,
                docId
        );
        assertThat(afterDeleteChunks).isZero();

        mockMvc.perform(get("/api/v1/documents/" + docId)
                        .header("Authorization", "Bearer " + ownerToken))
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
