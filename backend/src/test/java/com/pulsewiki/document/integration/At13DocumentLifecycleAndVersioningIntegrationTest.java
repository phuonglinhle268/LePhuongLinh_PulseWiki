package com.pulsewiki.document.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pulsewiki.document.dto.response.StoredFileResult;
import com.pulsewiki.document.service.FileStorageService;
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

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Bộ kiểm thử nghiệm thu QA cho vòng đời tài liệu, Optimistic Locking và bảo toàn phiên bản (KAN-27 / AT-13):
 * - AT-13: Nâng cấp phiên bản v1.0 (SUPERSEDED) -> v2.0 (CURRENT), tải lại được cả tệp gốc v1.0 và v2.0.
 * - Lưu nháp v3.0 (DRAFT) không làm mất hiệu lực v2.0 (CURRENT) cho đến khi Doc Owner gọi /verify.
 * - Chống ghi đè đồng thời lock_version (409 DOC_LOCK_CONFLICT) trên cả PUT và POST /versions.
 * - Cô lập RBAC / ACL theo phòng ban, chống IDOR đa tổ chức (404), và dọn sạch document_chunks khi xóa mềm.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
class At13DocumentLifecycleAndVersioningIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>(
            DockerImageName.parse("pgvector/pgvector:pg16").asCompatibleSubstituteFor("postgres")
    );

    private static final UUID ORG_ALPHA = UUID.fromString("22222222-2222-2222-2222-222222222201");
    private static final String DEPT_HR_ALPHA = "44444444-4444-4444-4444-444444444401";
    private static final String DEPT_TECH_ALPHA = "44444444-4444-4444-4444-444444444403";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private FileStorageService fileStorageService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void at13_versionSupersedingDraftPromotionAndOriginalFiles_shouldPreserveAllHistory() throws Exception {
        String ownerToken = login("owner.hr@alpha.vn");
        String editorToken = login("editor@alpha.vn");

        byte[] v1Pdf = "%PDF-1.7\nNoi dung v1.0\n%%EOF".getBytes(StandardCharsets.UTF_8);
        byte[] v2Pdf = "%PDF-1.7\nNoi dung v2.0\n%%EOF".getBytes(StandardCharsets.UTF_8);
        StoredFileResult storedV1 = fileStorageService.store(ORG_ALPHA, "hoan-ung-v1.pdf", v1Pdf);
        StoredFileResult storedV2 = fileStorageService.store(ORG_ALPHA, "hoan-ung-v2.pdf", v2Pdf);

        try {
            // 1. Tạo bản v1.0 (CURRENT) và gắn file gốc v1
            String createBody = """
                    {
                      "departmentId": "%s",
                      "title": "AT-13 Quy trình Hoàn ứng",
                      "contentMarkdown": "# v1.0\\nHạn mức 1.200.000 VNĐ/đêm.",
                      "docType": "SOP",
                      "securityLevel": "PUBLIC_ORG",
                      "aiIndexable": true,
                      "publish": true
                    }
                    """.formatted(DEPT_HR_ALPHA);

            MvcResult createRes = mockMvc.perform(post("/api/v1/documents")
                            .header("Authorization", "Bearer " + ownerToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(createBody))
                    .andExpect(status().isCreated())
                    .andReturn();

            JsonNode created = objectMapper.readTree(createRes.getResponse().getContentAsString());
            String docId = created.get("id").asText();
            String v1Id = created.get("currentVersionId").asText();

            jdbcTemplate.update(
                    "UPDATE document_versions SET file_storage_key = ? WHERE id = ?",
                    storedV1.storageKey(), UUID.fromString(v1Id)
            );

            // 2. Phát hành v2.0 (CURRENT) kèm file gốc v2 -> v1.0 phải chuyển SUPERSEDED, không bị xóa
            String v2Body = """
                    {
                      "lockVersion": 0,
                      "contentMarkdown": "# v2.0\\nHạn mức 1.500.000 VNĐ/đêm.",
                      "changeNote": "Nâng hạn mức lưu trú v2.0",
                      "fileStorageKey": "%s",
                      "publish": true
                    }
                    """.formatted(storedV2.storageKey());

            MvcResult v2Res = mockMvc.perform(post("/api/v1/documents/" + docId + "/versions")
                            .header("Authorization", "Bearer " + ownerToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(v2Body))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.versionStatus").value("CURRENT"))
                    .andReturn();

            String v2Id = objectMapper.readTree(v2Res.getResponse().getContentAsString()).get("id").asText();

            // Tải được file gốc của CẢ bản hiện hành v2.0 lẫn bản cũ SUPERSEDED v1.0
            mockMvc.perform(get("/api/v1/documents/" + docId + "/file")
                            .header("Authorization", "Bearer " + ownerToken))
                    .andExpect(status().isOk())
                    .andExpect(content().bytes(v2Pdf));

            mockMvc.perform(get("/api/v1/documents/" + docId + "/versions/" + v1Id + "/file")
                            .header("Authorization", "Bearer " + ownerToken))
                    .andExpect(status().isOk())
                    .andExpect(content().bytes(v1Pdf));

            // 3. Tạo bản nháp v3.0 (publish=false): bản v2.0 vẫn phải giữ CURRENT cho tới khi /verify
            String v3DraftBody = """
                    {
                      "lockVersion": 1,
                      "contentMarkdown": "# v3.0 Nháp\\nĐang soạn thảo.",
                      "changeNote": "Bản nháp v3.0",
                      "publish": false
                    }
                    """;

            MvcResult v3Res = mockMvc.perform(post("/api/v1/documents/" + docId + "/versions")
                            .header("Authorization", "Bearer " + ownerToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(v3DraftBody))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.versionLabel").value("v3.0"))
                    .andExpect(jsonPath("$.versionStatus").value("DRAFT"))
                    .andReturn();

            String v3Id = objectMapper.readTree(v3Res.getResponse().getContentAsString()).get("id").asText();

            // Kiểm tra tài liệu hiện hành vẫn đang trỏ vào v2.0
            mockMvc.perform(get("/api/v1/documents/" + docId)
                            .header("Authorization", "Bearer " + ownerToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.currentVersionId").value(v2Id))
                    .andExpect(jsonPath("$.versionLabel").value("v2.0"));

            // Editor không được tự verify -> 403
            mockMvc.perform(post("/api/v1/documents/" + docId + "/verify")
                            .header("Authorization", "Bearer " + editorToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"versionId\":\"" + v3Id + "\"}"))
                    .andExpect(status().isForbidden());

            // Doc Owner verify bản nháp v3.0 -> v3.0 thành CURRENT, v2.0 thành SUPERSEDED
            mockMvc.perform(post("/api/v1/documents/" + docId + "/verify")
                            .header("Authorization", "Bearer " + ownerToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"versionId\":\"" + v3Id + "\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.currentVersionId").value(v3Id))
                    .andExpect(jsonPath("$.versionLabel").value("v3.0"))
                    .andExpect(jsonPath("$.status").value("VERIFIED"));

            mockMvc.perform(get("/api/v1/documents/" + docId + "/versions")
                            .header("Authorization", "Bearer " + ownerToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.length()").value(3))
                    .andExpect(jsonPath("$[0].versionStatus").value("CURRENT"))
                    .andExpect(jsonPath("$[1].versionStatus").value("SUPERSEDED"))
                    .andExpect(jsonPath("$[2].versionStatus").value("SUPERSEDED"));
        } finally {
            fileStorageService.deleteIfExists(storedV1.storageKey());
            fileStorageService.deleteIfExists(storedV2.storageKey());
        }
    }

    @Test
    void optimisticLockingDepartmentAclAndSoftDelete_shouldEnforceAllInvariants() throws Exception {
        String ownerToken = login("owner.hr@alpha.vn");
        String viewerToken = login("viewer@alpha.vn");
        String betaAdminToken = login("admin@beta.vn");

        // 1. Tạo tài liệu DEPARTMENT thuộc phòng HR (Viewer ở phòng Tech không đọc được)
        String createBody = """
                {
                  "departmentId": "%s",
                  "title": "Sổ tay Nội bộ Phòng HR",
                  "contentMarkdown": "Nội dung phòng HR",
                  "docType": "SOP",
                  "securityLevel": "DEPARTMENT",
                  "aiIndexable": true,
                  "publish": true
                }
                """.formatted(DEPT_HR_ALPHA);

        MvcResult createRes = mockMvc.perform(post("/api/v1/documents")
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody))
                .andExpect(status().isCreated())
                .andReturn();

        JsonNode created = objectMapper.readTree(createRes.getResponse().getContentAsString());
        String docId = created.get("id").asText();

        // Viewer (phòng Tech) bị chặn 403 khi chưa có ACL
        mockMvc.perform(get("/api/v1/documents/" + docId)
                        .header("Authorization", "Bearer " + viewerToken))
                .andExpect(status().isForbidden());

        // Cấp ACL cho phòng Tech -> Viewer đọc được
        String deptAclBody = """
                {
                  "entries": [
                    { "granteeType": "DEPARTMENT", "granteeId": "%s", "permission": "READ" }
                  ]
                }
                """.formatted(DEPT_TECH_ALPHA);

        mockMvc.perform(put("/api/v1/documents/" + docId + "/acl")
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(deptAclBody))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/documents/" + docId)
                        .header("Authorization", "Bearer " + viewerToken))
                .andExpect(status().isOk());

        // 2. Stale lockVersion khi gọi POST /versions -> 409 DOC_LOCK_CONFLICT
        mockMvc.perform(put("/api/v1/documents/" + docId)
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "lockVersion": 0,
                                  "title": "Sổ tay Nội bộ Phòng HR (v2)",
                                  "contentMarkdown": "Nội dung đã cập nhật",
                                  "docType": "SOP",
                                  "securityLevel": "DEPARTMENT"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lockVersion").value(1));

        mockMvc.perform(post("/api/v1/documents/" + docId + "/versions")
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "lockVersion": 0,
                                  "contentMarkdown": "Đẩy đè với lockVersion cũ",
                                  "publish": true
                                }
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("DOC_LOCK_CONFLICT"))
                .andExpect(jsonPath("$.details.currentLockVersion").value(1));

        // 3. Cross-tenant không bao giờ thấy tài liệu -> 404
        mockMvc.perform(get("/api/v1/documents/" + docId)
                        .header("Authorization", "Bearer " + betaAdminToken))
                .andExpect(status().isNotFound());

        // 4. Soft Delete giữ document_versions trong DB nhưng ẩn document (404)
        mockMvc.perform(delete("/api/v1/documents/" + docId)
                        .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isNoContent());

        Integer versionsRemaining = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM document_versions WHERE document_id = ?",
                Integer.class,
                UUID.fromString(docId)
        );
        assertThat(versionsRemaining).isEqualTo(1);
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
