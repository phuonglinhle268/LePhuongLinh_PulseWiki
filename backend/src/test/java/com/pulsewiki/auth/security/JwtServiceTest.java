package com.pulsewiki.auth.security;

import com.pulsewiki.auth.model.enums.Role;
import com.pulsewiki.auth.model.enums.TokenType;
import com.pulsewiki.common.exception.ApiException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtServiceTest {

    private static final String TEST_SECRET = "test-jwt-secret-key-at-least-32-bytes-long-for-hs256-signing";
    private static final long ACCESS_EXP_MS = 1_800_000L;
    private static final long REFRESH_EXP_MS = 604_800_000L;

    private JwtService jwtService;
    private UUID userId;
    private UUID orgId;

    @BeforeEach
    void setUp() {
        JwtProperties properties = new JwtProperties(TEST_SECRET, ACCESS_EXP_MS, REFRESH_EXP_MS);
        jwtService = new JwtService(properties, Clock.systemUTC());
        userId = UUID.fromString("55555555-5555-5555-5555-555555555501");
        orgId = UUID.fromString("22222222-2222-2222-2222-222222222201");
    }

    @Test
    void generateAccessToken_shouldContainUserClaimsAndValidateAsAccessToken() {
        String token = jwtService.generateAccessToken(userId, orgId, "admin@alpha.vn", Role.COMPANY_ADMIN, 3);

        JwtClaims claims = jwtService.parseAndValidate(token, TokenType.ACCESS);

        assertThat(claims.userId()).isEqualTo(userId);
        assertThat(claims.orgId()).isEqualTo(orgId);
        assertThat(claims.email()).isEqualTo("admin@alpha.vn");
        assertThat(claims.role()).isEqualTo(Role.COMPANY_ADMIN);
        assertThat(claims.tokenVersion()).isEqualTo(3);
        assertThat(claims.tokenType()).isEqualTo(TokenType.ACCESS);
        assertThat(claims.expiresAt()).isAfter(claims.issuedAt());
    }

    @Test
    void generateRefreshToken_shouldValidateAsRefreshTokenAndFailAsAccessToken() {
        String refreshToken = jwtService.generateRefreshToken(userId, orgId, "admin@alpha.vn", Role.COMPANY_ADMIN, 1);

        JwtClaims claims = jwtService.parseAndValidate(refreshToken, TokenType.REFRESH);
        assertThat(claims.userId()).isEqualTo(userId);
        assertThat(claims.tokenType()).isEqualTo(TokenType.REFRESH);

        assertThatThrownBy(() -> jwtService.parseAndValidate(refreshToken, TokenType.ACCESS))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException apiEx = (ApiException) ex;
                    assertThat(apiEx.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED);
                    assertThat(apiEx.getErrorCode()).isEqualTo("AUTH_TOKEN_REVOKED");
                });
    }

    @Test
    void parseAndValidate_shouldRejectAccessTokenUsedAsRefreshToken() {
        String accessToken = jwtService.generateAccessToken(userId, orgId, "admin@alpha.vn", Role.COMPANY_ADMIN, 1);

        assertThatThrownBy(() -> jwtService.parseAndValidate(accessToken, TokenType.REFRESH))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException apiEx = (ApiException) ex;
                    assertThat(apiEx.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED);
                    assertThat(apiEx.getErrorCode()).isEqualTo("AUTH_TOKEN_REVOKED");
                });
    }

    @Test
    void parseAndValidate_shouldThrowExpiredException_whenTokenIsExpired() {
        Instant past = Instant.now().minusSeconds(3600);
        JwtProperties properties = new JwtProperties(TEST_SECRET, 60_000L, 60_000L);
        JwtService pastIssuer = new JwtService(properties, Clock.fixed(past, ZoneOffset.UTC));

        String expiredToken = pastIssuer.generateAccessToken(userId, orgId, "admin@alpha.vn", Role.VIEWER, 1);

        assertThatThrownBy(() -> jwtService.parseAndValidate(expiredToken, TokenType.ACCESS))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException apiEx = (ApiException) ex;
                    assertThat(apiEx.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED);
                    assertThat(apiEx.getErrorCode()).isEqualTo("AUTH_TOKEN_EXPIRED");
                });
    }

    @Test
    void parseAndValidate_shouldThrowRevokedException_whenTokenSignedWithDifferentSecret() {
        JwtProperties otherProps = new JwtProperties(
                "another-completely-different-secret-key-32-bytes-minimum",
                ACCESS_EXP_MS,
                REFRESH_EXP_MS
        );
        JwtService otherService = new JwtService(otherProps, Clock.systemUTC());
        String forgedToken = otherService.generateAccessToken(userId, orgId, "admin@alpha.vn", Role.COMPANY_ADMIN, 1);

        assertThatThrownBy(() -> jwtService.parseAndValidate(forgedToken, TokenType.ACCESS))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException apiEx = (ApiException) ex;
                    assertThat(apiEx.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED);
                    assertThat(apiEx.getErrorCode()).isEqualTo("AUTH_TOKEN_REVOKED");
                });
    }

    @Test
    void generateAccessToken_shouldSupportSystemAdminWithNullOrgId() {
        String token = jwtService.generateAccessToken(userId, null, "sysadmin@pulsewiki.io", Role.SYSTEM_ADMIN, 1);

        JwtClaims claims = jwtService.parseAndValidate(token, TokenType.ACCESS);

        assertThat(claims.orgId()).isNull();
        assertThat(claims.role()).isEqualTo(Role.SYSTEM_ADMIN);
    }

    @Test
    void userPrincipal_shouldExposeRoleAuthorityAndImmutableDepartments() {
        UUID deptId = UUID.fromString("44444444-4444-4444-4444-444444444401");
        UserPrincipal principal = new UserPrincipal(
                userId, orgId, "admin@alpha.vn", "Nguyễn Minh Quân",
                Role.COMPANY_ADMIN, 2, Set.of(deptId)
        );

        assertThat(principal.getAuthorities())
                .extracting("authority")
                .containsExactly("ROLE_COMPANY_ADMIN");
        assertThat(principal.isSystemAdmin()).isFalse();
        assertThat(principal.departmentIds()).containsExactly(deptId);
        assertThatThrownBy(() -> principal.departmentIds().add(UUID.randomUUID()))
                .isInstanceOf(UnsupportedOperationException.class);
    }
}
