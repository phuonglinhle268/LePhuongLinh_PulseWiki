package com.pulsewiki.audit.controller;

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

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Kiểm thử tích hợp cho API quét thử PII cục bộ POST /api/v1/security/pii/scan (KAN-19 / UC-20).
 * Xác minh đọc đúng chính sách pii_policy của công ty từ DB, mã lỗi 422 PII_BLOCKED và phân quyền RBAC.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
class PiiScannerControllerIntegrationTest {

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
    void resetOrgPolicy() {
        // Đưa chính sách PII mặc định của Alpha Tech về MASK_BEFORE_AI trước mỗi test
        jdbcTemplate.update(
                "UPDATE organizations SET settings_jsonb = " +
                        "'{\"review_cycle_days\": 90, \"pii_policy\": \"MASK_BEFORE_AI\", \"rag_min_rerank_score\": 0.45}'::jsonb " +
                        "WHERE slug = 'alpha-tech'"
        );
    }

    @Test
    void scanEndpoint_shouldApplyOrgDefaultPolicyAndSupportEnforcedBlock422() throws Exception {
        String adminToken = login("admin@alpha.vn", "PulseWiki@2026");

        // 1. Không truyền overridePolicy -> tự áp dụng MASK_BEFORE_AI của Alpha Tech
        mockMvc.perform(post("/api/v1/security/pii/scan")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "content", "Nhân viên Nguyễn An — CCCD: 079201012345 — SĐT: 0912345678"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.piiDetected").value(true))
                .andExpect(jsonPath("$.appliedPolicy").value("MASK_BEFORE_AI"))
                .andExpect(jsonPath("$.actionTaken").value("MASKED"))
                .andExpect(jsonPath("$.sanitizedTextForAi").value(org.hamcrest.Matchers.containsString("[REDACTED_CCCD]")))
                .andExpect(jsonPath("$.sanitizedTextForAi").value(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("079201012345"))));

        // 2. Bật enforce = true cùng chính sách BLOCK -> trả 422 PII_BLOCKED và không lộ giá trị gốc
        mockMvc.perform(post("/api/v1/security/pii/scan")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "content", "BẢNG LƯƠNG THÁNG 12\nHọ tên | Lương cơ bản | Thực lĩnh\nNguyễn A | 20.000.000 | 18.500.000",
                                "overridePolicy", "BLOCK",
                                "enforce", true
                        ))))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error").value("PII_BLOCKED"))
                .andExpect(jsonPath("$.details.payrollDetected").value(true))
                .andExpect(jsonPath("$.details.piiFlags").isArray());
    }

    @Test
    void scanEndpoint_shouldBlockViewerWith403Forbidden() throws Exception {
        String viewerToken = login("viewer@alpha.vn", "PulseWiki@2026");

        // Vai trò VIEWER không có quyền gọi API quét thử cấu hình PII
        mockMvc.perform(post("/api/v1/security/pii/scan")
                        .header("Authorization", "Bearer " + viewerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("content", "Nội dung kiểm tra"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("AUTH_FORBIDDEN"));
    }

    private String login(String email, String password) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", email, "password", password))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("accessToken").asText();
    }
}
