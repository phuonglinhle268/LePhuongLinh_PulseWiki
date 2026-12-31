package com.pulsewiki.audit.controller;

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

import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Integration test cho API Xuất Audit Log CSV an toàn ({@code GET /api/v1/audit-logs/export}, KAN-168 / UC-21).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
class AuditLogExportIntegrationTest {

    private static final String ALPHA_ORG_ID = "22222222-2222-2222-2222-222222222201";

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
    void exportAuditLogsCsv_asCompanyAdmin_returnsUtf8BomMasksPiiAndRecordsExportEvent() throws Exception {
        String adminToken = login("admin@alpha.vn", "PulseWiki@2026");

        // Chèn 1 bản ghi audit giả lập chứa số điện thoại/CCCD để kiểm chứng lớp lọc PII khi xuất CSV
        jdbcTemplate.update(
                """
                INSERT INTO audit_logs (id, org_id, actor_id, action, target_type, metadata_jsonb)
                VALUES (gen_random_uuid(), ?::uuid, '55555555-5555-5555-5555-555555555501'::uuid,
                        'TEST_EXPORT_CHECK', 'DOCUMENT', '{"note": "Lien he 0912345678 hoac CCCD 079095001234"}'::jsonb)
                """,
                ALPHA_ORG_ID
        );

        MvcResult result = mockMvc.perform(get("/api/v1/audit-logs/export")
                        .param("action", "TEST_EXPORT_CHECK")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", org.hamcrest.Matchers.startsWith("text/csv")))
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.containsString("audit-logs-")))
                .andReturn();

        byte[] bytes = result.getResponse().getContentAsByteArray();
        // Kiểm tra UTF-8 BOM (EF BB BF)
        assertThat(bytes.length).isGreaterThan(3);
        assertThat(bytes[0]).isEqualTo((byte) 0xEF);
        assertThat(bytes[1]).isEqualTo((byte) 0xBB);
        assertThat(bytes[2]).isEqualTo((byte) 0xBF);

        String csvText = new String(bytes, StandardCharsets.UTF_8);
        assertThat(csvText).contains("Thời gian (Giờ VN),Mã hành động,Mô tả thao tác");
        assertThat(csvText).contains("TEST_EXPORT_CHECK");
        // Đảm bảo 0% raw PII lọt ra file CSV
        assertThat(csvText).doesNotContain("0912345678");
        assertThat(csvText).doesNotContain("079095001234");

        // Kiểm tra sự kiện EXPORT_AUDIT_LOG đã được ghi vào bảng audit_logs
        Integer exportEventCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM audit_logs WHERE org_id = ?::uuid AND action = 'EXPORT_AUDIT_LOG'",
                Integer.class,
                ALPHA_ORG_ID
        );
        assertThat(exportEventCount).isNotNull().isGreaterThanOrEqualTo(1);
    }

    @Test
    void exportAuditLogsCsv_asDocOwnerOrViewer_returns403() throws Exception {
        String ownerToken = login("owner.hr@alpha.vn", "PulseWiki@2026");
        String viewerToken = login("viewer@alpha.vn", "PulseWiki@2026");

        mockMvc.perform(get("/api/v1/audit-logs/export")
                        .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/audit-logs/export")
                        .header("Authorization", "Bearer " + viewerToken))
                .andExpect(status().isForbidden());
    }

    @Test
    void exportAuditLogsCsv_invalidDateRange_returns400() throws Exception {
        String adminToken = login("admin@alpha.vn", "PulseWiki@2026");

        mockMvc.perform(get("/api/v1/audit-logs/export")
                        .param("from", "2026-12-31T00:00:00Z")
                        .param("to", "2026-12-01T00:00:00Z")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isBadRequest());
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
