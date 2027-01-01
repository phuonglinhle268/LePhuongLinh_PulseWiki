package com.pulsewiki.platform.integration;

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

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Bộ kiểm thử TDD & Bảo mật cho {@code SYSTEM_ADMIN} ({@code KAN-172} / {@code BR-SEC-01}).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
class SystemAdminSecurityAcceptanceIntegrationTest {

    private static final String ALPHA_ORG_ID = "22222222-2222-2222-2222-222222222201";
    private static final String BETA_ORG_ID = "22222222-2222-2222-2222-222222222202";
    private static final String ALPHA_DOC_ID = "66666666-6666-6666-6666-666666666601";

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
    void nonSystemAdminRoles_areBlockedFromAllPlatformEndpoints() throws Exception {
        List<String> nonPlatformTokens = List.of(
                login("admin@alpha.vn", "PulseWiki@2026").get("accessToken").asText(),
                login("owner.hr@alpha.vn", "PulseWiki@2026").get("accessToken").asText(),
                login("viewer@alpha.vn", "PulseWiki@2026").get("accessToken").asText()
        );

        String dummyId = UUID.randomUUID().toString();
        for (String token : nonPlatformTokens) {
            mockMvc.perform(get("/api/v1/platform/overview")
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isForbidden());
            mockMvc.perform(get("/api/v1/platform/tenants")
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isForbidden());
            mockMvc.perform(patch("/api/v1/platform/tenants/" + ALPHA_ORG_ID + "/status")
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"status\":\"SUSPENDED\"}"))
                    .andExpect(status().isForbidden());
            mockMvc.perform(get("/api/v1/platform/plans")
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isForbidden());
            mockMvc.perform(put("/api/v1/platform/plans/PRO")
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"name\":\"Pro\",\"monthlyPrice\":1,\"yearlyPrice\":1,\"maxMembers\":10,\"maxDepartments\":5,\"maxDocuments\":100,\"maxStorageGb\":10,\"monthlyAiQuota\":100}"))
                    .andExpect(status().isForbidden());
            mockMvc.perform(get("/api/v1/platform/enterprise-requests")
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isForbidden());
            mockMvc.perform(post("/api/v1/platform/enterprise-requests/" + dummyId + "/approve")
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"customLimits\":{\"maxMembers\":500}}"))
                    .andExpect(status().isForbidden());
            mockMvc.perform(post("/api/v1/platform/enterprise-requests/" + dummyId + "/reject")
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"reviewNote\":\"Denied\"}"))
                    .andExpect(status().isForbidden());
        }
    }

    @Test
    void systemAdmin_isBlockedFromAllTenantContentRagAuditBillingAndOrgApis() throws Exception {
        String sysAdminToken = login("sysadmin@pulsewiki.vn", "PulseWiki@2026").get("accessToken").asText();

        mockMvc.perform(get("/api/v1/documents")
                        .header("Authorization", "Bearer " + sysAdminToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/documents/" + ALPHA_DOC_ID)
                        .header("Authorization", "Bearer " + sysAdminToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/rag/ask")
                        .header("Authorization", "Bearer " + sysAdminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"Chính sách nghỉ phép là gì?\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/audit-logs")
                        .header("Authorization", "Bearer " + sysAdminToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/audit-logs/export")
                        .header("Authorization", "Bearer " + sysAdminToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/departments")
                        .header("Authorization", "Bearer " + sysAdminToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/users")
                        .header("Authorization", "Bearer " + sysAdminToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/billing/subscription")
                        .header("Authorization", "Bearer " + sysAdminToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/billing/usage")
                        .header("Authorization", "Bearer " + sysAdminToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/dashboard/health")
                        .header("Authorization", "Bearer " + sysAdminToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/knowledge-gaps")
                        .header("Authorization", "Bearer " + sysAdminToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/notifications")
                        .header("Authorization", "Bearer " + sysAdminToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/orgs/settings")
                        .header("Authorization", "Bearer " + sysAdminToken))
                .andExpect(status().isForbidden());
    }

    @Test
    void suspendedTenant_blocksLoginRefreshAndActiveApiCallsImmediately() throws Exception {
        String sysAdminToken = login("sysadmin@pulsewiki.vn", "PulseWiki@2026").get("accessToken").asText();
        JsonNode betaTokens = login("admin@beta.vn", "PulseWiki@2026");
        String betaAccess = betaTokens.get("accessToken").asText();
        String betaRefresh = betaTokens.get("refreshToken").asText();

        try {
            // Tạm khóa Beta Corp
            mockMvc.perform(patch("/api/v1/platform/tenants/" + BETA_ORG_ID + "/status")
                            .header("Authorization", "Bearer " + sysAdminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "status", "SUSPENDED",
                                    "reason", "Vi phạm điều khoản"
                            ))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("SUSPENDED"));

            // Mọi API bằng token cũ đều bị chặn 403 ORG_SUSPENDED
            mockMvc.perform(get("/api/v1/profile")
                            .header("Authorization", "Bearer " + betaAccess))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error").value("ORG_SUSPENDED"));

            mockMvc.perform(get("/api/v1/documents")
                            .header("Authorization", "Bearer " + betaAccess))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error").value("ORG_SUSPENDED"));

            // Refresh token bị chặn 403
            mockMvc.perform(post("/api/v1/auth/refresh")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of("refreshToken", betaRefresh))))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error").value("ORG_SUSPENDED"));

            // Đăng nhập mới cũng bị chặn 403
            mockMvc.perform(post("/api/v1/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "email", "admin@beta.vn",
                                    "password", "PulseWiki@2026"
                            ))))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error").value("ORG_SUSPENDED"));
        } finally {
            // Mở khóa lại Beta Corp -> hoạt động bình thường trở lại
            mockMvc.perform(patch("/api/v1/platform/tenants/" + BETA_ORG_ID + "/status")
                            .header("Authorization", "Bearer " + sysAdminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "status", "ACTIVE",
                                    "reason", "Đã khắc phục"
                            ))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("ACTIVE"));
        }

        JsonNode restoredTokens = login("admin@beta.vn", "PulseWiki@2026");
        mockMvc.perform(get("/api/v1/profile")
                        .header("Authorization", "Bearer " + restoredTokens.get("accessToken").asText()))
                .andExpect(status().isOk());
    }

    @Test
    void rejectEnterpriseRequest_keepsExistingPlanAndRecordsReviewNote() throws Exception {
        String sysAdminToken = login("sysadmin@pulsewiki.vn", "PulseWiki@2026").get("accessToken").asText();
        String betaAdminToken = login("admin@beta.vn", "PulseWiki@2026").get("accessToken").asText();

        MvcResult createRes = mockMvc.perform(post("/api/v1/billing/enterprise-request")
                        .header("Authorization", "Bearer " + betaAdminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "contactEmail", "ceo@beta.vn",
                                "note", "Xin nâng cấp thử nghiệm",
                                "maxMembers", 300
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        String reqId = objectMapper.readTree(createRes.getResponse().getContentAsString()).get("id").asText();

        MvcResult rejectRes = mockMvc.perform(post("/api/v1/platform/enterprise-requests/" + reqId + "/reject")
                        .header("Authorization", "Bearer " + sysAdminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "reviewNote", "Chưa đủ thông tin hợp đồng"
                        ))))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode rejected = objectMapper.readTree(rejectRes.getResponse().getContentAsString());
        assertThat(rejected.get("status").asText()).isEqualTo("REJECTED");
        assertThat(rejected.get("reviewNote").asText()).isEqualTo("Chưa đủ thông tin hợp đồng");

        MvcResult subRes = mockMvc.perform(get("/api/v1/billing/subscription")
                        .header("Authorization", "Bearer " + betaAdminToken))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(objectMapper.readTree(subRes.getResponse().getContentAsString()).get("planCode").asText())
                .isEqualTo("FREE");
    }

    private JsonNode login(String email, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", email,
                                "password", password
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }
}
