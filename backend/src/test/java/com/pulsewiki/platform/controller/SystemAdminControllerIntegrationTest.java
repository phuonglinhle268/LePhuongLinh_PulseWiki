package com.pulsewiki.platform.controller;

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

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Integration test cho API Quản trị Nền tảng {@code SYSTEM_ADMIN} ({@code KAN-171} / {@code UC-02}).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
class SystemAdminControllerIntegrationTest {

    private static final String BETA_ORG_ID = "22222222-2222-2222-2222-222222222202";

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>(
            DockerImageName.parse("pgvector/pgvector:pg16").asCompatibleSubstituteFor("postgres")
    );

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void platformApis_enforceSystemAdminRbacAndManageTenantsPlansAndEnterpriseRequests() throws Exception {
        String sysAdminToken = login("sysadmin@pulsewiki.vn", "PulseWiki@2026");
        String alphaAdminToken = login("admin@alpha.vn", "PulseWiki@2026");

        // 1. COMPANY_ADMIN không được gọi /api/v1/platform/** -> 403
        mockMvc.perform(get("/api/v1/platform/overview")
                        .header("Authorization", "Bearer " + alphaAdminToken))
                .andExpect(status().isForbidden());

        // 2. SYSTEM_ADMIN bị chặn đọc tài liệu tenant -> 403 (BR-SEC-01)
        mockMvc.perform(get("/api/v1/documents")
                        .header("Authorization", "Bearer " + sysAdminToken))
                .andExpect(status().isForbidden());

        // 3. SYSTEM_ADMIN xem overview & tenants
        MvcResult overviewRes = mockMvc.perform(get("/api/v1/platform/overview")
                        .header("Authorization", "Bearer " + sysAdminToken))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode overview = objectMapper.readTree(overviewRes.getResponse().getContentAsString());
        assertThat(overview.get("totalOrgs").asLong()).isGreaterThanOrEqualTo(2);

        // 4. COMPANY_ADMIN Alpha gửi yêu cầu nâng cấp ENTERPRISE
        MvcResult createReqRes = mockMvc.perform(post("/api/v1/billing/enterprise-request")
                        .header("Authorization", "Bearer " + alphaAdminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "contactEmail", "cto@alpha.vn",
                                "note", "Cần 1000 thành viên và 10 TB lưu trữ",
                                "maxMembers", 1000,
                                "maxStorageGb", 10240
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        String requestId = objectMapper.readTree(createReqRes.getResponse().getContentAsString())
                .get("id").asText();

        // 5. SYSTEM_ADMIN duyệt yêu cầu ENTERPRISE với customLimits
        mockMvc.perform(post("/api/v1/platform/enterprise-requests/" + requestId + "/approve")
                        .header("Authorization", "Bearer " + sysAdminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "customLimits", Map.of(
                                        "maxMembers", 800,
                                        "maxStorageGb", 8192,
                                        "monthlyAiQuota", 50000
                                ),
                                "reviewNote", "Đã ký hợp đồng Enterprise"
                        ))))
                .andExpect(status().isOk());

        // Kiểm tra Alpha Tech đã chuyển sang gói ENTERPRISE với customLimits
        MvcResult alphaSubRes = mockMvc.perform(get("/api/v1/billing/subscription")
                        .header("Authorization", "Bearer " + alphaAdminToken))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode alphaSub = objectMapper.readTree(alphaSubRes.getResponse().getContentAsString());
        assertThat(alphaSub.get("planCode").asText()).isEqualTo("ENTERPRISE");
        assertThat(alphaSub.get("maxMembers").asInt()).isEqualTo(800);
        assertThat(alphaSub.get("maxStorageGb").asInt()).isEqualTo(8192);
        assertThat(alphaSub.get("monthlyAiQuota").asInt()).isEqualTo(50000);

        // 6. SYSTEM_ADMIN cấu hình hạn mức mặc định gói PRO
        mockMvc.perform(put("/api/v1/platform/plans/PRO")
                        .header("Authorization", "Bearer " + sysAdminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Gói Chuyên nghiệp (Tổ chức / SME)",
                                "monthlyPrice", 590000,
                                "yearlyPrice", 5690000,
                                "maxMembers", 35,
                                "maxDepartments", 999,
                                "maxDocuments", 2000,
                                "maxStorageGb", 500,
                                "monthlyAiQuota", 1500
                        ))))
                .andExpect(status().isOk());

        // 7. SYSTEM_ADMIN tạm khóa Beta Corp -> user Beta bị chặn 403 ORG_SUSPENDED, mở lại -> 200 OK
        String betaAdminToken = login("admin@beta.vn", "PulseWiki@2026");
        mockMvc.perform(patch("/api/v1/platform/tenants/" + BETA_ORG_ID + "/status")
                        .header("Authorization", "Bearer " + sysAdminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "status", "SUSPENDED",
                                "reason", "Quá hạn thanh toán"
                        ))))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/profile")
                        .header("Authorization", "Bearer " + betaAdminToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(patch("/api/v1/platform/tenants/" + BETA_ORG_ID + "/status")
                        .header("Authorization", "Bearer " + sysAdminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "status", "ACTIVE",
                                "reason", "Đã thanh toán"
                        ))))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/profile")
                        .header("Authorization", "Bearer " + betaAdminToken))
                .andExpect(status().isOk());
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
        return objectMapper.readTree(result.getResponse().getContentAsString())
                .get("accessToken").asText();
    }
}
