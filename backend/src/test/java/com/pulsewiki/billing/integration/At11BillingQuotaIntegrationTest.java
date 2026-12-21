package com.pulsewiki.billing.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pulsewiki.billing.service.QuotaGuardService;
import com.pulsewiki.common.exception.ApiException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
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
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Bộ kiểm thử nghiệm thu Gói cước &amp; Hạn mức ({@code AT-11}, KAN-47) trên PostgreSQL 16 + pgvector:
 * - Đăng ký Workspace mới nhận mặc định gói {@code FREE} (5 thành viên, 10GB).
 * - Chạm trần 5 thành viên → chặn người thứ 6 ({@code 429 QUOTA_EXCEEDED}).
 * - Chặn vai trò không phải {@code COMPANY_ADMIN} nâng gói ({@code 403 AUTH_FORBIDDEN}).
 * - {@code COMPANY_ADMIN} nâng gói {@code PRO / BUSINESS} + Add-on → trần tăng ngay lập tức và mời thành công.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
class At11BillingQuotaIntegrationTest {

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
    private QuotaGuardService quotaGuardService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void at11_shouldBlockExceedingFreeQuotaEnforceUpgradeRbacAndUnlockAfterUpgrade() throws Exception {
        String slug = "at11-" + UUID.randomUUID().toString().substring(0, 8);
        String adminEmail = "admin@" + slug + ".vn";

        // 1. Đăng ký Workspace mới -> nhận gói FREE (5 thành viên, 10GB)
        MvcResult regRes = mockMvc.perform(post("/api/v1/auth/register-workspace")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "fullName", "Quản trị Viên",
                                "email", adminEmail,
                                "password", "PulseWiki@2026",
                                "workspaceName", "AT Eleven Corp",
                                "workspaceSlug", slug,
                                "workspaceType", "ORGANIZATION"
                        ))))
                .andExpect(status().isCreated())
                .andReturn();

        JsonNode regJson = objectMapper.readTree(regRes.getResponse().getContentAsString());
        String adminToken = regJson.path("accessToken").asText();
        UUID orgId = UUID.fromString(regJson.path("user").path("orgId").asText());

        // Lấy danh sách 3 gói FREE / PRO / BUSINESS
        mockMvc.perform(get("/api/v1/billing/plans")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].code").value("FREE"))
                .andExpect(jsonPath("$[1].code").value("PRO"))
                .andExpect(jsonPath("$[2].code").value("BUSINESS"))
                .andExpect(jsonPath("$[2].maxStorageGb").value(2048));

        // Lấy danh sách phòng ban mặc định của workspace vừa tạo
        MvcResult deptRes = mockMvc.perform(get("/api/v1/departments")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andReturn();
        String deptId = objectMapper.readTree(deptRes.getResponse().getContentAsString()).get(0).path("id").asText();

        // 2. Tạo thêm 4 thành viên (đủ trần 5/5 của gói FREE), trong đó có 1 DOC_OWNER
        String docOwnerEmail = "owner@" + slug + ".vn";
        String[] memberNames = {"", "", "Thành viên Hai", "Thành viên Ba", "Thành viên Bốn", "Thành viên Năm"};
        for (int i = 2; i <= 5; i++) {
            String email = (i == 2) ? docOwnerEmail : "member" + i + "@" + slug + ".vn";
            String role = (i == 2) ? "DOC_OWNER" : "VIEWER";
            mockMvc.perform(post("/api/v1/users")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "email", email,
                                    "fullName", memberNames[i],
                                    "password", "PulseWiki@2026",
                                    "role", role,
                                    "departmentIds", List.of(deptId)
                            ))))
                    .andExpect(status().isCreated());
        }

        // 3. Thử tạo thành viên thứ 6 khi đang ở FREE -> bị chặn 429 QUOTA_EXCEEDED
        mockMvc.perform(post("/api/v1/users")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "member6@" + slug + ".vn",
                                "fullName", "Thành viên Sáu",
                                "password", "PulseWiki@2026",
                                "role", "VIEWER",
                                "departmentIds", List.of(deptId)
                        ))))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.error").value("QUOTA_EXCEEDED"));

        // Kiểm tra Storage quota trên FREE (10GB = 10240MB)
        jdbcTemplate.update("UPDATE organizations SET storage_used_mb = 10235 WHERE id = ?", orgId);
        assertThatThrownBy(() -> quotaGuardService.checkStorageQuota(orgId, 10L))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getStatus()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS));

        // 4. DOC_OWNER thử gọi nâng gói -> bị chặn 403 AUTH_FORBIDDEN
        MvcResult ownerLogin = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + docOwnerEmail + "\",\"password\":\"PulseWiki@2026\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String ownerToken = objectMapper.readTree(ownerLogin.getResponse().getContentAsString()).path("accessToken").asText();

        mockMvc.perform(post("/api/v1/billing/upgrade")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"planCode\":\"PRO\",\"billingCycle\":\"MONTHLY\",\"extraSeats\":20,\"extraStorageGb\":0,\"extraAiQuota\":0}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("AUTH_FORBIDDEN"));

        // 5. COMPANY_ADMIN nâng gói PRO + Add-on +20 thành viên -> 200 OK, maxMembers = 50 (30 + 20), maxStorageGb = 500
        mockMvc.perform(post("/api/v1/billing/upgrade")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"planCode\":\"PRO\",\"billingCycle\":\"MONTHLY\",\"extraSeats\":20,\"extraStorageGb\":0,\"extraAiQuota\":0}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.planCode").value("PRO"))
                .andExpect(jsonPath("$.maxMembers").value(50))
                .andExpect(jsonPath("$.maxStorageGb").value(500));

        // 6. Tạo thành viên thứ 6 & kiểm tra Storage quota sau nâng gói -> thành công!
        mockMvc.perform(post("/api/v1/users")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "member6@" + slug + ".vn",
                                "fullName", "Thành viên Sáu",
                                "password", "PulseWiki@2026",
                                "role", "VIEWER",
                                "departmentIds", List.of(deptId)
                        ))))
                .andExpect(status().isCreated());

        assertThatCode(() -> quotaGuardService.checkStorageQuota(orgId, 10L)).doesNotThrowAnyException();

        mockMvc.perform(get("/api/v1/billing/usage")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.planCode").value("PRO"))
                .andExpect(jsonPath("$.membersUsed").value(6))
                .andExpect(jsonPath("$.maxMembers").value(50))
                .andExpect(jsonPath("$.storageUsedMb").value(10235))
                .andExpect(jsonPath("$.maxStorageGb").value(500));
    }
}
