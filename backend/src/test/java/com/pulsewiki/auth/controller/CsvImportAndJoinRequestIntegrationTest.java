package com.pulsewiki.auth.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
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

import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Integration test cho Import CSV nhân sự & Luồng JOIN_REQUEST mã mời (KAN-167 / UC-00, UC-03).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
class CsvImportAndJoinRequestIntegrationTest {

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

    @BeforeEach
    void cleanupTestRecords() {
        jdbcTemplate.update(
                "DELETE FROM join_requests WHERE org_id = ?::uuid",
                ALPHA_ORG_ID
        );
        jdbcTemplate.update(
                "DELETE FROM users WHERE org_id = ?::uuid AND email NOT IN ('admin@alpha.vn', 'owner.hr@alpha.vn', 'editor@alpha.vn', 'viewer@alpha.vn')",
                ALPHA_ORG_ID
        );
        jdbcTemplate.update(
                "UPDATE organizations SET join_code = 'ALPHA2026' WHERE id = ?::uuid",
                ALPHA_ORG_ID
        );
    }

    @Test
    void importCsv_createsValidUsersEnforcesMemberQuotaAndReportsPerRowErrors() throws Exception {
        String adminToken = login("admin@alpha.vn", "PulseWiki@2026");

        // Đưa Alpha Tech về gói FREE (max 5 thành viên) trong test này để kiểm chứng trần thành viên (đã có 4 -> thêm tối đa 1)
        jdbcTemplate.update(
                "UPDATE subscriptions SET plan_id = '11111111-1111-1111-1111-111111111101' WHERE org_id = ?::uuid",
                ALPHA_ORG_ID
        );

        String csv = """
                fullName,email,role,departmentName
                Nguyễn Thị CSV,csv.valid@alpha.vn,VIEWER,Sản phẩm & Kỹ thuật
                Người Vượt Trần,csv.overflow@alpha.vn,EDITOR,Sản phẩm & Kỹ thuật
                Sai Vai Trò,csv.badrole@alpha.vn,SYSTEM_ADMIN,Sản phẩm & Kỹ thuật
                Email Lỗi,not-an-email,VIEWER,Sản phẩm & Kỹ thuật
                """;

        MockMultipartFile file = new MockMultipartFile(
                "file",
                "members.csv",
                "text/csv",
                csv.getBytes(StandardCharsets.UTF_8)
        );

        mockMvc.perform(multipart("/api/v1/users/import-csv")
                        .file(file)
                        .param("defaultPassword", "PulseWiki@2026")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalRows").value(4))
                .andExpect(jsonPath("$.successCount").value(1))
                .andExpect(jsonPath("$.failedCount").value(3))
                .andExpect(jsonPath("$.results[0].success").value(true))
                .andExpect(jsonPath("$.results[1].success").value(false))
                .andExpect(jsonPath("$.results[2].success").value(false))
                .andExpect(jsonPath("$.results[3].success").value(false));

        // Tài khoản hợp lệ đăng nhập được ngay
        login("csv.valid@alpha.vn", "PulseWiki@2026");
    }

    @Test
    void joinRequestFlow_submitApproveRejectAndRotateJoinCode() throws Exception {
        String adminToken = login("admin@alpha.vn", "PulseWiki@2026");

        UUID deptId = jdbcTemplate.queryForObject(
                "SELECT id FROM departments WHERE org_id = ?::uuid AND deleted_at IS NULL LIMIT 1",
                UUID.class,
                ALPHA_ORG_ID
        );

        // 1. Nhân viên mới gửi yêu cầu gia nhập bằng mã mời ALPHA2026 (không cần đăng nhập)
        MvcResult submitRes = mockMvc.perform(post("/api/v1/auth/join-request")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "inviteCode", "ALPHA2026",
                                "fullName", "Lê Tân Binh",
                                "email", "newbie@alpha.vn",
                                "password", "Newbie@2026",
                                "note", "Nhân viên mới phòng Nhân sự"
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.email").value("newbie@alpha.vn"))
                .andReturn();

        String reqId1 = objectMapper.readTree(submitRes.getResponse().getContentAsString())
                .get("id").asText();

        // 2. Gửi thêm 1 yêu cầu thứ hai để test từ chối (reject)
        MvcResult submitRes2 = mockMvc.perform(post("/api/v1/auth/join-request")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "inviteCode", "ALPHA2026",
                                "fullName", "Người Bị Từ Chối",
                                "email", "rejected@alpha.vn",
                                "password", "Newbie@2026"
                        ))))
                .andExpect(status().isCreated())
                .andReturn();

        String reqId2 = objectMapper.readTree(submitRes2.getResponse().getContentAsString())
                .get("id").asText();

        // 3. Admin xem danh sách PENDING
        mockMvc.perform(get("/api/v1/join-requests?status=PENDING")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(greaterThanOrEqualTo(2)));

        // 4. Admin duyệt yêu cầu 1 -> tạo user ACTIVE & đăng nhập được ngay
        mockMvc.perform(post("/api/v1/join-requests/" + reqId1 + "/approve")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "role", "EDITOR",
                                "departmentIds", List.of(deptId.toString())
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("newbie@alpha.vn"))
                .andExpect(jsonPath("$.role").value("EDITOR"))
                .andExpect(jsonPath("$.status").value("ACTIVE"));

        login("newbie@alpha.vn", "Newbie@2026");

        // 5. Admin từ chối yêu cầu 2
        mockMvc.perform(post("/api/v1/join-requests/" + reqId2 + "/reject")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"));

        // 6. Admin xoay vòng mã mời -> mã cũ ALPHA2026 không dùng được nữa
        MvcResult rotateRes = mockMvc.perform(post("/api/v1/orgs/settings/rotate-join-code")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andReturn();
        String newJoinCode = objectMapper.readTree(rotateRes.getResponse().getContentAsString())
                .get("joinCode").asText();

        mockMvc.perform(post("/api/v1/auth/join-request")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "inviteCode", "ALPHA2026",
                                "fullName", "Dùng Mã Cũ",
                                "email", "oldcode@alpha.vn",
                                "password", "Newbie@2026"
                        ))))
                .andExpect(status().isNotFound());

        mockMvc.perform(post("/api/v1/auth/join-request")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "inviteCode", newJoinCode,
                                "fullName", "Dùng Mã Mới",
                                "email", "newcode@alpha.vn",
                                "password", "Newbie@2026"
                        ))))
                .andExpect(status().isCreated());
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
