package com.pulsewiki.idp.controller;

import com.pulsewiki.document.service.FileStorageService;
import com.pulsewiki.idp.dto.response.AiSuggestedMetadata;
import com.pulsewiki.idp.service.GeminiClient;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.nio.charset.StandardCharsets;

import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Kiểm thử tích hợp cho Smart Upload Analyze (`POST /api/v1/idp/analyze`) — KAN-30 / UC-09 / UC-10:
 * - Chặn ảnh scan nhạy cảm (sensitiveDeclared=true) ngay tại server, tuyệt đối không gọi Cloud OCR.
 * - Quét PII cục bộ trước khi gọi AI gợi ý Metadata.
 * - Phát hiện tài liệu cũ tương đồng trong cùng org kèm link tài liệu gốc & 2 lựa chọn UPDATE_VERSION / CREATE_NEW.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
class IdpAnalyzeIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>(
            DockerImageName.parse("pgvector/pgvector:pg16").asCompatibleSubstituteFor("postgres")
    );

    private static final String DEPT_HR_ALPHA = "44444444-4444-4444-4444-444444444401";
    private static final String DOC_ALPHA_HOAN_UNG = "66666666-6666-6666-6666-666666666601";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private com.fasterxml.jackson.databind.ObjectMapper objectMapper;

    @Autowired
    private FileStorageService fileStorageService;

    @MockitoBean
    private GeminiClient geminiClient;

    @Test
    void analyze_shouldMaskPiiBeforeCallingAiAndDetectExistingDocumentWithTwoChoices() throws Exception {
        String ownerToken = login("owner.hr@alpha.vn");

        when(geminiClient.suggestMetadata(anyString())).thenReturn(new AiSuggestedMetadata(
                "Quy trình Hoàn ứng & Thanh toán Công tác phí",
                com.pulsewiki.document.model.enums.DocType.SOP,
                com.pulsewiki.document.model.enums.SecurityLevel.PUBLIC_ORG,
                java.util.List.of("hoàn-ứng", "công-tác-phí"),
                "Quy trình hoàn ứng mới cập nhật.",
                false
        ));

        // Tải lên file Markdown có chứa CCCD (bị MASK_BEFORE_AI che mờ trước khi gửi AI)
        // và có tiêu đề trùng với tài liệu seed "Quy trình Hoàn ứng & Thanh toán Công tác phí"
        byte[] mdBytes = ("# Quy trình Hoàn ứng & Thanh toán Công tác phí\n"
                + "Người phụ trách: Nguyễn Văn A - CCCD: 079095001234\n"
                + "Hạn mức lưu trú mới: 1.800.000 VNĐ/đêm.")
                .getBytes(StandardCharsets.UTF_8);

        MockMultipartFile file = new MockMultipartFile(
                "file",
                "quy-trinh-hoan-ung-v3.md",
                "text/markdown",
                mdBytes
        );

        MvcResult res = mockMvc.perform(multipart("/api/v1/idp/analyze")
                        .file(file)
                        .param("departmentId", DEPT_HR_ALPHA)
                        .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.storageKey").isNotEmpty())
                .andExpect(jsonPath("$.piiScan.piiDetected").value(true))
                .andExpect(jsonPath("$.piiScan.actionTaken").value("MASKED"))
                .andExpect(jsonPath("$.suggestedMetadata.suggestedTitle").value("Quy trình Hoàn ứng & Thanh toán Công tác phí"))
                .andExpect(jsonPath("$.matchedDocument.documentId").value(DOC_ALPHA_HOAN_UNG))
                .andExpect(jsonPath("$.matchedDocument.documentUrl").value("/documents/" + DOC_ALPHA_HOAN_UNG))
                .andExpect(jsonPath("$.availableActions[0]").value("UPDATE_VERSION"))
                .andExpect(jsonPath("$.availableActions[1]").value("CREATE_NEW"))
                .andReturn();

        // Đảm bảo GeminiClient chỉ nhận bản văn bản ĐÃ CHE MỜ, không bao giờ nhận CCCD thô 079095001234
        verify(geminiClient).suggestMetadata(org.mockito.ArgumentMatchers.argThat(
                text -> text.contains("[REDACTED_CCCD]") && !text.contains("079095001234")
        ));

        String storageKey = objectMapper.readTree(res.getResponse().getContentAsString()).get("storageKey").asText();
        fileStorageService.deleteIfExists(storageKey);
    }

    @Test
    void analyze_shouldBlockSensitiveScanImageWith422AndNeverCallCloudOcr() throws Exception {
        String ownerToken = login("owner.hr@alpha.vn");

        byte[] pngBytes = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x01, 0x02};
        MockMultipartFile imageFile = new MockMultipartFile(
                "file",
                "bang-luong-scan.png",
                "image/png",
                pngBytes
        );

        mockMvc.perform(multipart("/api/v1/idp/analyze")
                        .file(imageFile)
                        .param("departmentId", DEPT_HR_ALPHA)
                        .param("sensitiveDeclared", "true")
                        .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error").value("PII_BLOCKED"));

        verify(geminiClient, never()).ocrVietnameseDocument(org.mockito.ArgumentMatchers.any(), anyString(), anyBoolean());
    }

    @Test
    void analyze_shouldRejectViewerWith403Forbidden() throws Exception {
        String viewerToken = login("viewer@alpha.vn");
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "note.txt",
                "text/plain",
                "Nội dung bình thường".getBytes(StandardCharsets.UTF_8)
        );

        mockMvc.perform(multipart("/api/v1/idp/analyze")
                        .file(file)
                        .param("departmentId", DEPT_HR_ALPHA)
                        .header("Authorization", "Bearer " + viewerToken))
                .andExpect(status().isForbidden());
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
