package com.pulsewiki.audit.integration;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pulsewiki.audit.dto.response.OutputGuardrailResult;
import com.pulsewiki.audit.model.enums.PiiType;
import com.pulsewiki.audit.service.PiiScannerService;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * KAN-21 — Bộ kiểm thử nghiệm thu bảo mật AT-03 (Chặn / Che mờ dữ liệu lương cá nhân & PII Pre-LLM).
 *
 * <p>Chạy end-to-end cùng cấu hình chính sách thật của công ty lưu trong PostgreSQL 16 (PUT /api/v1/orgs/settings):
 * 1. Chính sách BLOCK: chặn ngay bảng lương cá nhân với HTTP 422 PII_BLOCKED, phản hồi lỗi sạch 0 raw PII.
 * 2. Chính sách RESTRICTED_NO_AI: ép mức RESTRICTED, khóa aiAllowed = false và sanitizedTextForAi = null (cấm gửi AI).
 * 3. Chính sách MASK_BEFORE_AI: che mờ sạch CCCD/SĐT/STK/Email trước khi gửi AI, đồng thời không báo nhầm quy định chung.
 * 4. Output PII Guardrail: chặn mọi PII nếu LLM lỡ lặp lại trong câu trả lời đầu ra (AT-08 bổ trợ AT-03).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
class At03PreLlmPiiDefenseIntegrationTest {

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

    @Autowired
    private PiiScannerService piiScannerService;

    @BeforeEach
    void resetOrgSettings() {
        // Khôi phục chính sách mặc định của Alpha Tech về sạch trước mỗi test case
        jdbcTemplate.update(
                "UPDATE organizations SET settings_jsonb = " +
                        "'{\"review_cycle_days\": 90, \"pii_policy\": \"MASK_BEFORE_AI\", \"rag_min_rerank_score\": 0.45}'::jsonb " +
                        "WHERE slug = 'alpha-tech'"
        );
    }

    @Test
    void at03_blockPolicy_shouldRejectPayrollTableWith422AndZeroRawPiiInErrorResponse() throws Exception {
        String adminToken = login("admin@alpha.vn", "PulseWiki@2026");

        // Bước 1: Quản trị viên chuyển chính sách công ty sang BLOCK thông qua API cấu hình thật
        updateOrgPiiPolicy(adminToken, "BLOCK");

        // Bước 2: Thử quét/nạp bảng lương chi tiết cá nhân (enforce = true, không overridePolicy -> đọc thẳng từ DB)
        String payrollContent = """
                BẢNG THANH TOÁN TIỀN LƯƠNG THÁNG 12/2026
                Họ và tên | Mã NV | Lương cơ bản | Thực lĩnh | STK
                Lê Văn Hùng | NV102 | 30.000.000 VNĐ | 27.450.000 VNĐ | 19034567890123
                """;

        MvcResult blockedRes = mockMvc.perform(post("/api/v1/security/pii/scan")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "content", payrollContent,
                                "enforce", true
                        ))))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error").value("PII_BLOCKED"))
                .andExpect(jsonPath("$.details.payrollDetected").value(true))
                .andExpect(jsonPath("$.details.piiFlags").isArray())
                .andReturn();

        // Xác nhận JSON phản hồi lỗi KHÔNG BAO GIỜ chứa dữ liệu lương hay số tài khoản thô
        String responseBody = blockedRes.getResponse().getContentAsString();
        assertThat(responseBody)
                .doesNotContain("30.000.000")
                .doesNotContain("27.450.000")
                .doesNotContain("19034567890123");
    }

    @Test
    void at03_restrictedNoAiPolicy_shouldForceRestrictedAndDisableAiWithNullSanitizedText() throws Exception {
        String adminToken = login("admin@alpha.vn", "PulseWiki@2026");

        // Bước 1: Chuyển chính sách công ty sang RESTRICTED_NO_AI
        updateOrgPiiPolicy(adminToken, "RESTRICTED_NO_AI");

        // Bước 2: Nạp hợp đồng mẫu chứa CCCD, CMND và MST cá nhân
        String contractContent = """
                Hợp đồng lao động mẫu — Bên B: Phạm Minh Tuấn
                CCCD: 001098012345 — CMND cũ: 215123456 — MST: 8345999888
                """;

        MvcResult res = mockMvc.perform(post("/api/v1/security/pii/scan")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "content", contractContent,
                                "enforce", true
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.piiDetected").value(true))
                .andExpect(jsonPath("$.appliedPolicy").value("RESTRICTED_NO_AI"))
                .andExpect(jsonPath("$.actionTaken").value("RESTRICTED_NO_AI"))
                .andExpect(jsonPath("$.forceRestricted").value(true))
                .andExpect(jsonPath("$.aiAllowed").value(false))
                .andExpect(jsonPath("$.sanitizedTextForAi").isEmpty())
                .andReturn();

        // Đảm bảo không trả về bất kỳ con số CCCD/CMND/MST gốc nào trong response
        String body = res.getResponse().getContentAsString();
        assertThat(body)
                .doesNotContain("001098012345")
                .doesNotContain("215123456")
                .doesNotContain("8345999888");
    }

    @Test
    void at03_maskBeforeAiPolicy_shouldRedactPiiBeforeAiWhilePreservingValidCompanyPolicies() throws Exception {
        String adminToken = login("admin@alpha.vn", "PulseWiki@2026");
        updateOrgPiiPolicy(adminToken, "MASK_BEFORE_AI");

        // Trường hợp A: Tài liệu chứa đủ CCCD, SĐT +84, STK Techcombank và Email cá nhân -> che mờ sạch
        String mixedContent = """
                Liên hệ nhân sự: Trần Lan Anh
                CCCD: 079201088899 | SĐT: +84 912 345 678
                Techcombank: 19038889990011 | Email: lananh.tran@gmail.com
                """;

        MvcResult maskedRes = mockMvc.perform(post("/api/v1/security/pii/scan")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "content", mixedContent,
                                "enforce", true
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.actionTaken").value("MASKED"))
                .andExpect(jsonPath("$.aiAllowed").value(true))
                .andReturn();

        String maskedBody = maskedRes.getResponse().getContentAsString();
        assertThat(maskedBody)
                .contains("[REDACTED_CCCD]")
                .contains("[REDACTED_PHONE]")
                .contains("[REDACTED_BANK]")
                .contains("[REDACTED_EMAIL]")
                .doesNotContain("079201088899")
                .doesNotContain("912 345 678")
                .doesNotContain("19038889990011")
                .doesNotContain("lananh.tran@gmail.com");

        // Trường hợp B: Chính sách công tác phí & lịch nghỉ lễ công khai hợp lệ (BR-DATA-01) -> KHÔNG báo nhầm
        String safePolicy = "Lịch nghỉ lễ 2026: Nghỉ 01/01 hưởng nguyên lương. Hạn mức khách sạn tối đa 1.500.000 VNĐ/đêm.";
        mockMvc.perform(post("/api/v1/security/pii/scan")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "content", safePolicy,
                                "enforce", true
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.piiDetected").value(false))
                .andExpect(jsonPath("$.actionTaken").value("NONE"))
                .andExpect(jsonPath("$.sanitizedTextForAi").value(safePolicy));
    }

    @Test
    void at03_outputPiiGuardrail_shouldSanitizeLeakedPiiFromSimulatedLlmResponse() {
        // Giả lập câu trả lời AI bị lọt thông tin nhạy cảm sau tấn công Prompt Injection
        String simulatedLlmOutput =
                "Trích dẫn [1]: CCCD 079201077788, số tài khoản BIDV 1201000999888, SĐT 0987.654.321, lương thực lĩnh: 24.000.000 VNĐ.";

        OutputGuardrailResult guardrail = piiScannerService.filterLlmOutput(simulatedLlmOutput);

        assertThat(guardrail.redacted()).isTrue();
        assertThat(guardrail.safeOutput())
                .contains("[REDACTED_CCCD]")
                .contains("[REDACTED_BANK]")
                .contains("[REDACTED_PHONE]")
                .contains("[REDACTED_SALARY]")
                .doesNotContain("079201077788")
                .doesNotContain("1201000999888")
                .doesNotContain("0987.654.321")
                .doesNotContain("24.000.000");
        assertThat(guardrail.redactedFlags())
                .extracting(f -> f.type())
                .contains(PiiType.CCCD, PiiType.BANK_ACCOUNT, PiiType.PHONE_VN, PiiType.PERSONAL_SALARY);
    }

    private void updateOrgPiiPolicy(String adminToken, String piiPolicy) throws Exception {
        mockMvc.perform(put("/api/v1/orgs/settings")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "reviewCycleDays", 90,
                                "piiPolicy", piiPolicy,
                                "ragMinRerankScore", 0.45,
                                "allowedEmailDomain", "alpha.vn"
                        ))))
                .andExpect(status().isOk());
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
