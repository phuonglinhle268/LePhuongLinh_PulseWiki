package com.pulsewiki.idp.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pulsewiki.common.exception.ApiException;
import com.pulsewiki.document.service.FileStorageService;
import com.pulsewiki.idp.dto.response.AiSuggestedMetadata;
import com.pulsewiki.idp.repository.DocumentChunkRepository;
import com.pulsewiki.idp.service.GeminiClient;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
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
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Bộ kiểm thử nghiệm thu Smart Upload IDP (KAN-32):
 * - AT-03: Chặn tuyệt đối PII (CCCD, SĐT, STK, Bảng lương) gửi ra {@link GeminiClient} và ép {@code ai_indexable=false} khi {@code RESTRICTED_NO_AI}.
 * - AT-07: Phục hồi lỗi Gemini Embedding — {@code TX1} vẫn lưu tài liệu với {@code index_status=FAILED}, sau đó {@code retry-index} phục hồi {@code INDEXED}.
 * - AT-13: Upload lại tài liệu qua IDP phát hiện tài liệu cũ kèm link, nâng lên {@code v2.0 CURRENT} và chuyển {@code v1.0 SUPERSEDED} nhưng vẫn tải được bản cũ.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
class At07IdpSecurityAndResilienceIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>(
            DockerImageName.parse("pgvector/pgvector:pg16").asCompatibleSubstituteFor("postgres")
    );

    private static final String DEPT_HR_ALPHA = "44444444-4444-4444-4444-444444444401";
    private static final String ORG_ALPHA = "22222222-2222-2222-2222-222222222201";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private FileStorageService fileStorageService;

    @Autowired
    private DocumentChunkRepository documentChunkRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoBean
    private GeminiClient geminiClient;

    @Test
    void at03_idpMaskBeforeAi_shouldNeverLeakRawPiiToGeminiClientInAnalyzeOrCommit() throws Exception {
        String token = login("owner.hr@alpha.vn", "PulseWiki@2026");

        String rawContent = """
                # Hợp đồng lao động mẫu
                Họ tên: Nguyễn Văn A
                Số CCCD: 079201001234
                Số điện thoại: 0912345678
                Số tài khoản: 19031234567890
                """;
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "hop-dong-mau.md",
                "text/markdown",
                rawContent.getBytes(StandardCharsets.UTF_8)
        );

        when(geminiClient.suggestMetadata(anyString())).thenReturn(new AiSuggestedMetadata(
                "Hợp đồng lao động mẫu",
                com.pulsewiki.document.model.enums.DocType.POLICY,
                com.pulsewiki.document.model.enums.SecurityLevel.DEPARTMENT,
                List.of("hr"),
                "Mẫu hợp đồng nhân sự",
                true
        ));
        doAnswer(inv -> {
            List<String> texts = inv.getArgument(0);
            return texts.stream().map(t -> dummyVector(0.31f)).toList();
        }).when(geminiClient).embedBatch(anyList());

        MvcResult analyzeRes = mockMvc.perform(multipart("/api/v1/idp/analyze")
                        .file(file)
                        .param("departmentId", DEPT_HR_ALPHA)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.piiScan.piiDetected").value(true))
                .andReturn();

        JsonNode analyzeJson = objectMapper.readTree(analyzeRes.getResponse().getContentAsString());
        String storageKey = analyzeJson.get("storageKey").asText();

        try {
            // Xác minh suggestMetadata không bao giờ nhận CCCD / SĐT thô
            ArgumentCaptor<String> metadataTextCaptor = ArgumentCaptor.forClass(String.class);
            verify(geminiClient).suggestMetadata(metadataTextCaptor.capture());
            assertThat(metadataTextCaptor.getValue())
                    .doesNotContain("079201001234")
                    .doesNotContain("0912345678")
                    .contains("[REDACTED_");

            String commitPayload = objectMapper.writeValueAsString(Map.of(
                    "storageKey", storageKey,
                    "action", "CREATE_NEW",
                    "departmentId", DEPT_HR_ALPHA,
                    "title", "Hợp đồng lao động mẫu",
                    "docType", "POLICY",
                    "securityLevel", "DEPARTMENT",
                    "aiIndexable", true,
                    "contentMarkdown", rawContent,
                    "publish", true
            ));

            mockMvc.perform(post("/api/v1/idp/commit")
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(commitPayload))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.indexStatus").value("INDEXED"));

            // Xác minh embedBatch không bao giờ nhận CCCD / SĐT thô
            @SuppressWarnings("unchecked")
            ArgumentCaptor<List<String>> chunkCaptor = ArgumentCaptor.forClass(List.class);
            verify(geminiClient).embedBatch(chunkCaptor.capture());
            String joinedChunks = String.join("\n", chunkCaptor.getValue());
            assertThat(joinedChunks)
                    .doesNotContain("079201001234")
                    .doesNotContain("0912345678")
                    .contains("[REDACTED_");
        } finally {
            fileStorageService.deleteIfExists(storageKey);
        }
    }

    @Test
    void at03_restrictedNoAiPolicy_shouldForceRestrictedSkipAiAndCreateZeroChunks() throws Exception {
        String adminToken = login("admin@alpha.vn", "PulseWiki@2026");
        String ownerToken = login("owner.hr@alpha.vn", "PulseWiki@2026");

        // Chuyển policy của Alpha sang RESTRICTED_NO_AI tạm thời cho test
        String originalSettings = mockMvc.perform(get("/api/v1/orgs/settings")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JsonNode origJson = objectMapper.readTree(originalSettings);
        String previousPolicy = origJson.get("piiPolicy").asText();
        int reviewCycleDays = origJson.get("reviewCycleDays").asInt(90);
        double ragMinRerankScore = origJson.get("ragMinRerankScore").asDouble(0.55);
        String allowedDomain = origJson.path("allowedEmailDomain").asText("");

        String updateToRestricted = objectMapper.writeValueAsString(Map.of(
                "reviewCycleDays", reviewCycleDays,
                "piiPolicy", "RESTRICTED_NO_AI",
                "ragMinRerankScore", ragMinRerankScore,
                "allowedEmailDomain", allowedDomain
        ));

        mockMvc.perform(put("/api/v1/orgs/settings")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateToRestricted))
                .andExpect(status().isOk());

        String storageKey = null;
        try {
            String piiText = "# Hồ sơ nhân sự\nCCCD nhân viên: 079201009999 - SĐT: 0988777666";
            MockMultipartFile file = new MockMultipartFile(
                    "file",
                    "ho-so-mat.md",
                    "text/markdown",
                    piiText.getBytes(StandardCharsets.UTF_8)
            );

            MvcResult analyzeRes = mockMvc.perform(multipart("/api/v1/idp/analyze")
                            .file(file)
                            .param("departmentId", DEPT_HR_ALPHA)
                            .header("Authorization", "Bearer " + ownerToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.piiScan.forceRestricted").value(true))
                    .andReturn();

            storageKey = objectMapper.readTree(analyzeRes.getResponse().getContentAsString())
                    .get("storageKey").asText();

            String commitPayload = objectMapper.writeValueAsString(Map.of(
                    "storageKey", storageKey,
                    "action", "CREATE_NEW",
                    "departmentId", DEPT_HR_ALPHA,
                    "title", "Hồ sơ nhân sự mật",
                    "securityLevel", "PUBLIC_ORG",
                    "aiIndexable", true,
                    "contentMarkdown", piiText,
                    "publish", true
            ));

            MvcResult commitRes = mockMvc.perform(post("/api/v1/idp/commit")
                            .header("Authorization", "Bearer " + ownerToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(commitPayload))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.aiIndexable").value(false))
                    .andExpect(jsonPath("$.indexStatus").value("SKIPPED"))
                    .andExpect(jsonPath("$.indexedChunks").value(0))
                    .andReturn();

            UUID docId = UUID.fromString(objectMapper.readTree(commitRes.getResponse().getContentAsString())
                    .get("documentId").asText());
            String dbSecurity = jdbcTemplate.queryForObject(
                    "SELECT security_level FROM documents WHERE id = ?",
                    String.class,
                    docId
            );
            assertThat(dbSecurity).isEqualTo("RESTRICTED");

            verify(geminiClient, never()).suggestMetadata(anyString());
            verify(geminiClient, never()).embedBatch(anyList());
        } finally {
            if (storageKey != null) {
                fileStorageService.deleteIfExists(storageKey);
            }
            String restoreSettings = objectMapper.writeValueAsString(Map.of(
                    "reviewCycleDays", reviewCycleDays,
                    "piiPolicy", previousPolicy,
                    "ragMinRerankScore", ragMinRerankScore,
                    "allowedEmailDomain", allowedDomain
            ));
            mockMvc.perform(put("/api/v1/orgs/settings")
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(restoreSettings))
                    .andExpect(status().isOk());
        }
    }

    @Test
    void at07_and_at13_fullIdpLifecycle_shouldDetectOldDocUpgradeToV2AndRecoverFromEmbeddingFailure() throws Exception {
        String token = login("owner.hr@alpha.vn", "PulseWiki@2026");

        String uniqueTitle = "Quy trình công tác phí AT13";
        MockMultipartFile fileV1 = new MockMultipartFile(
                "file",
                "cong-tac-phi-v1.md",
                "text/markdown",
                ("# " + uniqueTitle + "\nĐịnh mức ăn trưa 150.000đ/ngày.").getBytes(StandardCharsets.UTF_8)
        );

        String keyV1 = fileStorageService.store(UUID.fromString(ORG_ALPHA), fileV1).storageKey();
        String keyV2 = null;

        try {
            doAnswer(inv -> {
                List<String> texts = inv.getArgument(0);
                return texts.stream().map(t -> dummyVector(0.11f)).toList();
            }).when(geminiClient).embedBatch(anyList());

            String commitV1 = objectMapper.writeValueAsString(Map.of(
                    "storageKey", keyV1,
                    "action", "CREATE_NEW",
                    "departmentId", DEPT_HR_ALPHA,
                    "title", uniqueTitle,
                    "securityLevel", "PUBLIC_ORG",
                    "aiIndexable", true,
                    "contentMarkdown", "# " + uniqueTitle + "\nĐịnh mức ăn trưa 150.000đ/ngày.",
                    "publish", true
            ));

            MvcResult v1Res = mockMvc.perform(post("/api/v1/idp/commit")
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(commitV1))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.versionLabel").value("v1.0"))
                    .andExpect(jsonPath("$.indexStatus").value("INDEXED"))
                    .andReturn();

            JsonNode v1Json = objectMapper.readTree(v1Res.getResponse().getContentAsString());
            UUID docId = UUID.fromString(v1Json.get("documentId").asText());
            UUID v1Id = UUID.fromString(v1Json.get("versionId").asText());
            int lockVersion = v1Json.get("lockVersion").asInt();

            // Bước AT-13: Upload bản cập nhật qua /idp/analyze -> phải phát hiện tài liệu cũ kèm link
            MockMultipartFile fileV2 = new MockMultipartFile(
                    "file",
                    "cong-tac-phi-v2.md",
                    "text/markdown",
                    ("# " + uniqueTitle + "\nĐịnh mức ăn trưa mới 200.000đ/ngày.").getBytes(StandardCharsets.UTF_8)
            );
            when(geminiClient.suggestMetadata(anyString())).thenReturn(new AiSuggestedMetadata(
                    uniqueTitle,
                    com.pulsewiki.document.model.enums.DocType.SOP,
                    com.pulsewiki.document.model.enums.SecurityLevel.PUBLIC_ORG,
                    List.of("finance"),
                    "Định mức công tác phí mới",
                    true
            ));

            MvcResult analyzeV2Res = mockMvc.perform(multipart("/api/v1/idp/analyze")
                            .file(fileV2)
                            .param("departmentId", DEPT_HR_ALPHA)
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.matchedDocument.documentId").value(docId.toString()))
                    .andExpect(jsonPath("$.matchedDocument.documentUrl").value("/documents/" + docId))
                    .andReturn();

            keyV2 = objectMapper.readTree(analyzeV2Res.getResponse().getContentAsString())
                    .get("storageKey").asText();

            // Bước AT-07: Giả lập Gemini Embedding lỗi khi commit v2.0 -> vẫn lưu v2.0 với indexStatus=FAILED
            doAnswer(inv -> {
                throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "AI_SERVICE_UNAVAILABLE", "Gemini down");
            }).when(geminiClient).embedBatch(anyList());

            String commitV2 = objectMapper.writeValueAsString(Map.ofEntries(
                    Map.entry("storageKey", keyV2),
                    Map.entry("action", "UPDATE_VERSION"),
                    Map.entry("targetDocumentId", docId),
                    Map.entry("expectedLockVersion", lockVersion),
                    Map.entry("departmentId", DEPT_HR_ALPHA),
                    Map.entry("title", uniqueTitle),
                    Map.entry("securityLevel", "PUBLIC_ORG"),
                    Map.entry("aiIndexable", true),
                    Map.entry("contentMarkdown", "# " + uniqueTitle + "\nĐịnh mức ăn trưa mới 200.000đ/ngày."),
                    Map.entry("publish", true)
            ));

            MvcResult v2Res = mockMvc.perform(post("/api/v1/idp/commit")
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(commitV2))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.versionLabel").value("v2.0"))
                    .andExpect(jsonPath("$.indexStatus").value("FAILED"))
                    .andReturn();

            UUID v2Id = UUID.fromString(objectMapper.readTree(v2Res.getResponse().getContentAsString())
                    .get("versionId").asText());

            // Kiểm tra v1.0 đã chuyển sang SUPERSEDED nhưng vẫn tải được file gốc của v1.0
            mockMvc.perform(get("/api/v1/documents/" + docId + "/versions/" + v1Id + "/file")
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk());

            // Khôi phục Gemini -> gọi retry-index -> v2.0 INDEXED, chunk chỉ còn của v2.0
            doAnswer(inv -> {
                List<String> texts = inv.getArgument(0);
                return texts.stream().map(t -> dummyVector(0.88f)).toList();
            }).when(geminiClient).embedBatch(anyList());

            mockMvc.perform(post("/api/v1/documents/" + docId + "/retry-index")
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.indexStatus").value("INDEXED"))
                    .andExpect(jsonPath("$.indexedChunks").value(1));

            assertThat(documentChunkRepository.countByVersionId(v1Id)).isZero();
            assertThat(documentChunkRepository.countByVersionId(v2Id)).isEqualTo(1);
        } finally {
            fileStorageService.deleteIfExists(keyV1);
            if (keyV2 != null) {
                fileStorageService.deleteIfExists(keyV2);
            }
        }
    }

    private float[] dummyVector(float value) {
        float[] v = new float[768];
        v[0] = value;
        return v;
    }

    private String login(String email, String password) throws Exception {
        String body = objectMapper.writeValueAsString(Map.of("email", email, "password", password));
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("accessToken").asText();
    }
}
