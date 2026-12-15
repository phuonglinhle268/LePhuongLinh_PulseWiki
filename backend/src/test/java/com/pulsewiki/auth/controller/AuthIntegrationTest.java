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
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
class AuthIntegrationTest {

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
    private PasswordEncoder passwordEncoder;

    @BeforeEach
    void resetDemoUserState() {
        jdbcTemplate.update(
                "UPDATE users SET failed_login_attempts = 0, locked_until = NULL, status = 'ACTIVE', token_version = 1 " +
                        "WHERE email IN ('admin@alpha.vn', 'viewer@alpha.vn', 'editor@alpha.vn')"
        );
        jdbcTemplate.update(
                "UPDATE organizations SET status = 'ACTIVE' WHERE slug = 'alpha-tech'"
        );
    }

    @Test
    void loginWithSeededDemoAccount_shouldSucceedAndAuthenticateMeEndpoint() throws Exception {
        MvcResult loginResult = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "admin@alpha.vn",
                                "password", "PulseWiki@2026"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.refreshToken").isNotEmpty())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.user.email").value("admin@alpha.vn"))
                .andExpect(jsonPath("$.user.role").value("COMPANY_ADMIN"))
                .andReturn();

        JsonNode body = objectMapper.readTree(loginResult.getResponse().getContentAsString());
        String accessToken = body.get("accessToken").asText();

        mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("admin@alpha.vn"))
                .andExpect(jsonPath("$.orgId").value("22222222-2222-2222-2222-222222222201"))
                .andExpect(jsonPath("$.role").value("COMPANY_ADMIN"))
                .andExpect(jsonPath("$.departmentIds").isArray());
    }

    @Test
    void login_fiveFailedAttempts_shouldPersistLockout15MinutesAndWriteCleanAuditLog() throws Exception {
        for (int i = 1; i <= 4; i++) {
            mockMvc.perform(post("/api/v1/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "email", "viewer@alpha.vn",
                                    "password", "WrongPassword!" + i
                            ))))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.error").value("AUTH_INVALID_CREDENTIALS"));
        }

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "viewer@alpha.vn",
                                "password", "WrongPassword!5"
                        ))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("AUTH_ACCOUNT_LOCKED"))
                .andExpect(jsonPath("$.details.lockedUntil").isNotEmpty());

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "viewer@alpha.vn",
                                "password", "PulseWiki@2026"
                        ))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("AUTH_ACCOUNT_LOCKED"));

        Integer lockedAuditCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM audit_logs WHERE action = 'LOGIN_LOCKED' AND metadata_jsonb::text NOT LIKE '%WrongPassword%'",
                Integer.class
        );
        assertThat(lockedAuditCount).isGreaterThanOrEqualTo(1);
    }

    @Test
    void changePassword_shouldImmediatelyRevokePreviousAccessAndRefreshTokens() throws Exception {
        String originalHash = jdbcTemplate.queryForObject(
                "SELECT password_hash FROM users WHERE email = 'editor@alpha.vn'",
                String.class
        );
        try {
            MvcResult loginRes = mockMvc.perform(post("/api/v1/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "email", "editor@alpha.vn",
                                    "password", "PulseWiki@2026"
                            ))))
                    .andExpect(status().isOk())
                    .andReturn();

            JsonNode loginJson = objectMapper.readTree(loginRes.getResponse().getContentAsString());
            String oldAccessToken = loginJson.get("accessToken").asText();
            String oldRefreshToken = loginJson.get("refreshToken").asText();

            mockMvc.perform(post("/api/v1/auth/change-password")
                            .header("Authorization", "Bearer " + oldAccessToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "currentPassword", "PulseWiki@2026",
                                    "newPassword", "EditorNewPass@2027"
                            ))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.tokenVersion").value(2));

            mockMvc.perform(get("/api/v1/auth/me")
                            .header("Authorization", "Bearer " + oldAccessToken))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.error").value("AUTH_TOKEN_REVOKED"));

            mockMvc.perform(post("/api/v1/auth/refresh")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "refreshToken", oldRefreshToken
                            ))))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.error").value("AUTH_TOKEN_REVOKED"));

            mockMvc.perform(post("/api/v1/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "email", "editor@alpha.vn",
                                    "password", "EditorNewPass@2027"
                            ))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.accessToken").isNotEmpty());
        } finally {
            jdbcTemplate.update(
                    "UPDATE users SET password_hash = ?, token_version = 1 WHERE email = 'editor@alpha.vn'",
                    originalHash != null ? originalHash : passwordEncoder.encode("PulseWiki@2026")
            );
        }
    }

    @Test
    void refresh_shouldIssueNewTokensAndRejectAccessTokenAsRefresh() throws Exception {
        MvcResult loginRes = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "admin@alpha.vn",
                                "password", "PulseWiki@2026"
                        ))))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode loginJson = objectMapper.readTree(loginRes.getResponse().getContentAsString());
        String accessToken = loginJson.get("accessToken").asText();
        String refreshToken = loginJson.get("refreshToken").asText();

        mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("refreshToken", refreshToken))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.refreshToken").isNotEmpty());

        mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("refreshToken", accessToken))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("AUTH_TOKEN_REVOKED"));
    }

    @Test
    void protectedEndpoint_shouldReturn401WithoutToken_and403WhenOrgSuspended() throws Exception {
        mockMvc.perform(get("/api/v1/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("AUTH_TOKEN_REVOKED"));

        MvcResult loginRes = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "admin@alpha.vn",
                                "password", "PulseWiki@2026"
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        String accessToken = objectMapper.readTree(loginRes.getResponse().getContentAsString())
                .get("accessToken").asText();

        jdbcTemplate.update("UPDATE organizations SET status = 'SUSPENDED' WHERE slug = 'alpha-tech'");

        mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("ORG_SUSPENDED"));
    }

    @Test
    void malformedJsonBody_shouldReturn400BadRequest_not500() throws Exception {
        mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{refreshToken:invalid-unquoted-json}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("BAD_REQUEST"));
    }

    @Test
    void jsonResponses_shouldIncludeUtf8CharsetHeader() throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "admin@alpha.vn",
                                "password", "PulseWiki@2026"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.fullName").value("Nguyễn Minh Quân"))
                .andReturn();

        assertThat(res.getResponse().getContentType())
                .containsIgnoringCase("application/json")
                .containsIgnoringCase("charset=UTF-8");
    }
}
