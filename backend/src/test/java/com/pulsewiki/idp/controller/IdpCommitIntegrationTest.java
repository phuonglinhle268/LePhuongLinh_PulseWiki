package com.pulsewiki.idp.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pulsewiki.common.exception.ApiException;
import com.pulsewiki.document.service.FileStorageService;
import com.pulsewiki.idp.repository.DocumentChunkRepository;
import com.pulsewiki.idp.service.GeminiClient;
import org.junit.jupiter.api.Test;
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
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Kiểm thử tích hợp End-to-End cho {@code POST /api/v1/idp/commit} và {@code POST /api/v1/documents/{id}/retry-index} (KAN-31):
 * - Tách giao dịch TX1 (PENDING) -> gọi Gemini Embedding ngoài TX -> TX2 (lưu vector(768) vào pgvector & INDEXED).
 * - Khi Gemini lỗi, TX1 vẫn giữ tài liệu với index_status=FAILED và retry-index khôi phục thành INDEXED.
 * - Hỗ trợ UPDATE_VERSION: chuyển bản cũ sang SUPERSEDED và thay thế toàn bộ chunks sang bản CURRENT.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
class IdpCommitIntegrationTest {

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
    private FileStorageService fileStorageService;

    @Autowired
    private DocumentChunkRepository documentChunkRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoBean
    private GeminiClient geminiClient;

    @Test
    void commitCreateAndUpdateVersion_shouldPersistChunksInPgvectorAndSupersedeOldChunks() throws Exception {
        String token = login("owner.hr@alpha.vn", "PulseWiki@2026");

        MockMultipartFile fileV1 = new MockMultipartFile(
                "file",
                "sop-nghi-phep.md",
                "text/markdown",
                "# Quy trình nghỉ phép\nNhân viên gửi đơn trước 3 ngày.".getBytes(StandardCharsets.UTF_8)
        );
        String storageKeyV1 = fileStorageService.store(
                UUID.fromString("22222222-2222-2222-2222-222222222201"),
                fileV1
        ).storageKey();

        try {
            when(geminiClient.embedBatch(anyList()))
                    .thenAnswer(inv -> {
                        List<String> texts = inv.getArgument(0);
                        return texts.stream().map(t -> dummyVector(0.15f)).toList();
                    });

            String createPayload = objectMapper.writeValueAsString(Map.of(
                    "storageKey", storageKeyV1,
                    "action", "CREATE_NEW",
                    "departmentId", DEPT_HR_ALPHA,
                    "title", "Quy trình nghỉ phép năm 2026",
                    "docType", "SOP",
                    "securityLevel", "PUBLIC_ORG",
                    "aiIndexable", true,
                    "contentMarkdown", "# Quy trình nghỉ phép\nNhân viên gửi đơn trước 3 ngày.",
                    "publish", true
            ));

            MvcResult createRes = mockMvc.perform(post("/api/v1/idp/commit")
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(createPayload))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.versionLabel").value("v1.0"))
                    .andExpect(jsonPath("$.status").value("VERIFIED"))
                    .andExpect(jsonPath("$.indexStatus").value("INDEXED"))
                    .andExpect(jsonPath("$.indexedChunks").value(1))
                    .andReturn();

            JsonNode created = objectMapper.readTree(createRes.getResponse().getContentAsString());
            UUID docId = UUID.fromString(created.get("documentId").asText());
            UUID v1Id = UUID.fromString(created.get("versionId").asText());
            int lockV0 = created.get("lockVersion").asInt();

            assertThat(documentChunkRepository.countByVersionId(v1Id)).isEqualTo(1);

            // Chống ghi đè đồng thời với lockVersion sai -> 409 DOC_LOCK_CONFLICT
            String stalePayload = objectMapper.writeValueAsString(Map.of(
                    "storageKey", storageKeyV1,
                    "action", "UPDATE_VERSION",
                    "targetDocumentId", docId,
                    "expectedLockVersion", lockV0 + 99,
                    "departmentId", DEPT_HR_ALPHA,
                    "title", "Quy trình nghỉ phép v2",
                    "contentMarkdown", "# Cập nhật\nNội dung mới.",
                    "publish", true
            ));
            mockMvc.perform(post("/api/v1/idp/commit")
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(stalePayload))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error").value("DOC_LOCK_CONFLICT"));

            // Cập nhật phiên bản v2.0 CURRENT -> xóa chunk v1.0, lưu chunk v2.0
            String updatePayload = objectMapper.writeValueAsString(Map.ofEntries(
                    Map.entry("storageKey", storageKeyV1),
                    Map.entry("action", "UPDATE_VERSION"),
                    Map.entry("targetDocumentId", docId),
                    Map.entry("expectedLockVersion", lockV0),
                    Map.entry("departmentId", DEPT_HR_ALPHA),
                    Map.entry("title", "Quy trình nghỉ phép năm 2026 (v2)"),
                    Map.entry("docType", "SOP"),
                    Map.entry("securityLevel", "PUBLIC_ORG"),
                    Map.entry("aiIndexable", true),
                    Map.entry("contentMarkdown", "# Quy trình nghỉ phép v2\nCập nhật quy định gửi đơn trước 5 ngày."),
                    Map.entry("publish", true)
            ));

            MvcResult updateRes = mockMvc.perform(post("/api/v1/idp/commit")
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(updatePayload))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.versionLabel").value("v2.0"))
                    .andExpect(jsonPath("$.indexStatus").value("INDEXED"))
                    .andReturn();

            UUID v2Id = UUID.fromString(objectMapper.readTree(updateRes.getResponse().getContentAsString())
                    .get("versionId").asText());
            assertThat(documentChunkRepository.countByVersionId(v1Id)).isZero();
            assertThat(documentChunkRepository.countByVersionId(v2Id)).isEqualTo(1);
        } finally {
            fileStorageService.deleteIfExists(storageKeyV1);
        }
    }

    @Test
    void commitWhenAiFails_shouldKeepDocAsFailedAndAllowRetryIndex() throws Exception {
        String token = login("owner.hr@alpha.vn", "PulseWiki@2026");

        MockMultipartFile file = new MockMultipartFile(
                "file",
                "retry-test.md",
                "text/markdown",
                "# Bảo mật nội bộ\nKhông chia sẻ mật khẩu.".getBytes(StandardCharsets.UTF_8)
        );
        String storageKey = fileStorageService.store(
                UUID.fromString("22222222-2222-2222-2222-222222222201"),
                file
        ).storageKey();

        try {
            when(geminiClient.embedBatch(anyList()))
                    .thenThrow(new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "AI_SERVICE_UNAVAILABLE", "Timeout"));

            String payload = objectMapper.writeValueAsString(Map.of(
                    "storageKey", storageKey,
                    "action", "CREATE_NEW",
                    "departmentId", DEPT_HR_ALPHA,
                    "title", "Tài liệu test Retry Index",
                    "contentMarkdown", "# Bảo mật nội bộ\nKhông chia sẻ mật khẩu.",
                    "publish", true
            ));

            MvcResult commitRes = mockMvc.perform(post("/api/v1/idp/commit")
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(payload))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.indexStatus").value("FAILED"))
                    .andExpect(jsonPath("$.indexedChunks").value(0))
                    .andReturn();

            JsonNode created = objectMapper.readTree(commitRes.getResponse().getContentAsString());
            UUID docId = UUID.fromString(created.get("documentId").asText());
            UUID verId = UUID.fromString(created.get("versionId").asText());

            // Xác nhận bản ghi DB đã commit ở TX1 với index_status = FAILED
            String dbStatus = jdbcTemplate.queryForObject(
                    "SELECT index_status FROM documents WHERE id = ?",
                    String.class,
                    docId
            );
            assertThat(dbStatus).isEqualTo("FAILED");

            // Khôi phục Gemini -> gọi POST /api/v1/documents/{id}/retry-index
            doAnswer(inv -> {
                List<String> texts = inv.getArgument(0);
                return texts.stream().map(t -> dummyVector(0.42f)).toList();
            }).when(geminiClient).embedBatch(anyList());

            mockMvc.perform(post("/api/v1/documents/" + docId + "/retry-index")
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.indexStatus").value("INDEXED"))
                    .andExpect(jsonPath("$.indexedChunks").value(1));

            assertThat(documentChunkRepository.countByVersionId(verId)).isEqualTo(1);
        } finally {
            fileStorageService.deleteIfExists(storageKey);
        }
    }

    @Test
    void commit_shouldRejectViewerWith403AndCrossTenantStorageKeyWith403() throws Exception {
        String viewerToken = login("viewer@alpha.vn", "PulseWiki@2026");
        String ownerToken = login("owner.hr@alpha.vn", "PulseWiki@2026");

        String payload = objectMapper.writeValueAsString(Map.of(
                "storageKey", "22222222-2222-2222-2222-222222222202/other-org-file.md",
                "action", "CREATE_NEW",
                "departmentId", DEPT_HR_ALPHA,
                "title", "Test cross tenant",
                "contentMarkdown", "Nội dung",
                "publish", true
        ));

        mockMvc.perform(post("/api/v1/idp/commit")
                        .header("Authorization", "Bearer " + viewerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/idp/commit")
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isForbidden());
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
