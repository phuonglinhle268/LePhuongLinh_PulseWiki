package com.pulsewiki.document.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Kiểm thử tích hợp cho CRUD Wiki (KAN-24 / UC-05 / BR-CONS-02 / BR-SEC-01):
 * - Tạo mới Wiki (bản nháp / xuất bản theo RBAC), đọc chi tiết và lọc danh sách theo 3 mức bảo mật.
 * - Chống ghi đè đồng thời bằng Optimistic Locking (lock_version -> 409 DOC_LOCK_CONFLICT).
 * - Tích hợp Pre-LLM PiiScannerService (ép RESTRICTED + ai_indexable=false hoặc chặn 422).
 * - Chia sẻ document_acl tường minh cho tài liệu RESTRICTED và cô lập tuyệt đối đa tổ chức.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
class DocumentCrudIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>(
            DockerImageName.parse("pgvector/pgvector:pg16").asCompatibleSubstituteFor("postgres")
    );

    private static final String DEPT_HR_ALPHA = "44444444-4444-4444-4444-444444444401";
    private static final String DEPT_TECH_ALPHA = "44444444-4444-4444-4444-444444444403";
    private static final String USER_VIEWER_ALPHA = "55555555-5555-5555-5555-555555555504";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void createAndUpdateWiki_shouldEnforceOptimisticLockingAndReturn409OnStaleLockVersion() throws Exception {
        String ownerToken = login("owner.hr@alpha.vn");

        // 1. Doc Owner tạo và xuất bản tài liệu Wiki mới
        String createBody = """
                {
                  "departmentId": "%s",
                  "title": "Quy trình Onboarding Kỹ sư Mới",
                  "contentMarkdown": "# Bước 1\\nNhận máy tính và tài khoản nội bộ.",
                  "docType": "SOP",
                  "securityLevel": "DEPARTMENT",
                  "aiIndexable": true,
                  "publish": true,
                  "tags": ["onboarding", "kỹ-thuật"]
                }
                """.formatted(DEPT_HR_ALPHA);

        MvcResult createRes = mockMvc.perform(post("/api/v1/documents")
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.title").value("Quy trình Onboarding Kỹ sư Mới"))
                .andExpect(jsonPath("$.status").value("VERIFIED"))
                .andExpect(jsonPath("$.securityLevel").value("DEPARTMENT"))
                .andExpect(jsonPath("$.aiIndexable").value(true))
                .andExpect(jsonPath("$.lockVersion").value(0))
                .andExpect(jsonPath("$.versionLabel").value("v1.0"))
                .andReturn();

        JsonNode created = objectMapper.readTree(createRes.getResponse().getContentAsString());
        String docId = created.get("id").asText();

        // 2. Cập nhật đúng lockVersion = 0 -> thành công và tăng lockVersion lên 1
        String validUpdateBody = """
                {
                  "lockVersion": 0,
                  "title": "Quy trình Onboarding Kỹ sư Mới (Cập nhật)",
                  "contentMarkdown": "# Bước 1\\nNhận máy tính, tài khoản và đọc sổ tay văn hóa.",
                  "docType": "SOP",
                  "securityLevel": "PUBLIC_ORG",
                  "aiIndexable": false
                }
                """;

        mockMvc.perform(put("/api/v1/documents/" + docId)
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validUpdateBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Quy trình Onboarding Kỹ sư Mới (Cập nhật)"))
                .andExpect(jsonPath("$.securityLevel").value("PUBLIC_ORG"))
                .andExpect(jsonPath("$.aiIndexable").value(false))
                .andExpect(jsonPath("$.indexStatus").value("SKIPPED"))
                .andExpect(jsonPath("$.lockVersion").value(1));

        // 3. Người thứ hai gửi bản cập nhật với lockVersion = 0 đã cũ -> bị chặn 409 DOC_LOCK_CONFLICT
        String staleUpdateBody = """
                {
                  "lockVersion": 0,
                  "title": "Ghi đè từ tab cũ",
                  "contentMarkdown": "Nội dung cũ",
                  "docType": "SOP",
                  "securityLevel": "PUBLIC_ORG",
                  "aiIndexable": true
                }
                """;

        mockMvc.perform(put("/api/v1/documents/" + docId)
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(staleUpdateBody))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("DOC_LOCK_CONFLICT"))
                .andExpect(jsonPath("$.details.currentLockVersion").value(1));
    }

    @Test
    void securityLevelsAndAcl_shouldIsolateRestrictedDocsAndCrossOrgTenants() throws Exception {
        String ownerToken = login("owner.hr@alpha.vn");
        String viewerToken = login("viewer@alpha.vn");
        String betaAdminToken = login("admin@beta.vn");

        // 1. Doc Owner tạo tài liệu RESTRICTED trong phòng HR
        String restrictedBody = """
                {
                  "departmentId": "%s",
                  "title": "Chính sách Lương Thưởng Ban Giám Đốc",
                  "contentMarkdown": "Tài liệu mật nội bộ chỉ chia sẻ theo ACL.",
                  "docType": "POLICY",
                  "securityLevel": "RESTRICTED",
                  "aiIndexable": false,
                  "publish": true
                }
                """.formatted(DEPT_HR_ALPHA);

        MvcResult res = mockMvc.perform(post("/api/v1/documents")
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(restrictedBody))
                .andExpect(status().isCreated())
                .andReturn();

        String docId = objectMapper.readTree(res.getResponse().getContentAsString()).get("id").asText();

        // 2. Viewer (ở phòng Tech, chưa được cấp ACL) bị chặn 403 khi mở tài liệu RESTRICTED
        mockMvc.perform(get("/api/v1/documents/" + docId)
                        .header("Authorization", "Bearer " + viewerToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("AUTH_FORBIDDEN"));

        // 3. Admin của công ty khác (Beta Corp) luôn nhận 404 (chống IDOR chéo tenant)
        mockMvc.perform(get("/api/v1/documents/" + docId)
                        .header("Authorization", "Bearer " + betaAdminToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("RESOURCE_NOT_FOUND"));

        // 4. Doc Owner cấp quyền READ tường minh trong document_acl cho Viewer
        String aclBody = """
                {
                  "entries": [
                    {
                      "granteeType": "USER",
                      "granteeId": "%s",
                      "permission": "READ"
                    }
                  ]
                }
                """.formatted(USER_VIEWER_ALPHA);

        mockMvc.perform(put("/api/v1/documents/" + docId + "/acl")
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(aclBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].granteeId").value(USER_VIEWER_ALPHA))
                .andExpect(jsonPath("$[0].permission").value("READ"));

        // 5. Sau khi có ACL, Viewer đọc được tài liệu RESTRICTED bình thường
        mockMvc.perform(get("/api/v1/documents/" + docId)
                        .header("Authorization", "Bearer " + viewerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(docId));
    }

    @Test
    void rbacAndPii_shouldBlockViewerCreateAndEditorDirectPublish_andApplyOrgPiiPolicy() throws Exception {
        String viewerToken = login("viewer@alpha.vn");
        String editorToken = login("editor@alpha.vn");

        // 1. Viewer không được phép tạo tài liệu Wiki -> 403
        String viewerBody = """
                {
                  "departmentId": "%s",
                  "title": "Thử tạo trái phép",
                  "contentMarkdown": "Nội dung",
                  "docType": "OTHER",
                  "securityLevel": "PUBLIC_ORG"
                }
                """.formatted(DEPT_TECH_ALPHA);

        mockMvc.perform(post("/api/v1/documents")
                        .header("Authorization", "Bearer " + viewerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(viewerBody))
                .andExpect(status().isForbidden());

        // 2. Editor gửi publish=true -> bị chặn 403 vì phải lưu nháp hoặc gửi Doc Owner duyệt
        String editorPublishBody = """
                {
                  "departmentId": "%s",
                  "title": "Tài liệu kỹ thuật",
                  "contentMarkdown": "Nội dung sạch",
                  "docType": "SOP",
                  "securityLevel": "DEPARTMENT",
                  "publish": true
                }
                """.formatted(DEPT_TECH_ALPHA);

        mockMvc.perform(post("/api/v1/documents")
                        .header("Authorization", "Bearer " + editorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(editorPublishBody))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("AUTH_FORBIDDEN"));

        // 3. Editor lưu nháp hợp lệ có chứa CCCD dưới chính sách MASK_BEFORE_AI -> tạo nháp kèm piiFlags an toàn (0 raw CCCD)
        String editorDraftWithPii = """
                {
                  "departmentId": "%s",
                  "title": "Biên bản bàn giao thiết bị",
                  "contentMarkdown": "Người nhận: Nguyễn Văn A - CCCD: 079095001234",
                  "docType": "OTHER",
                  "securityLevel": "DEPARTMENT",
                  "publish": false
                }
                """.formatted(DEPT_TECH_ALPHA);

        mockMvc.perform(post("/api/v1/documents")
                        .header("Authorization", "Bearer " + editorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(editorDraftWithPii))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.piiFlags[0].type").value("CCCD"))
                .andExpect(jsonPath("$.piiFlags[0].count").value(1));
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
