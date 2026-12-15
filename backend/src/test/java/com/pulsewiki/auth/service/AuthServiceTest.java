package com.pulsewiki.auth.service;

import com.pulsewiki.audit.service.AuditEventService;
import com.pulsewiki.auth.dto.request.ChangePasswordRequest;
import com.pulsewiki.auth.dto.request.LoginRequest;
import com.pulsewiki.auth.dto.request.RefreshTokenRequest;
import com.pulsewiki.auth.dto.response.AuthTokenResponse;
import com.pulsewiki.auth.dto.response.ChangePasswordResponse;
import com.pulsewiki.auth.model.entity.OrganizationEntity;
import com.pulsewiki.auth.model.entity.UserEntity;
import com.pulsewiki.auth.model.enums.OrganizationStatus;
import com.pulsewiki.auth.model.enums.Role;
import com.pulsewiki.auth.model.enums.UserStatus;
import com.pulsewiki.auth.repository.OrganizationRepository;
import com.pulsewiki.auth.repository.UserRepository;
import com.pulsewiki.auth.security.JwtProperties;
import com.pulsewiki.auth.security.JwtService;
import com.pulsewiki.auth.security.UserPrincipal;
import com.pulsewiki.common.exception.ApiException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    private static final String TEST_SECRET = "test-jwt-secret-key-at-least-32-bytes-long-for-hs256-signing";
    private static final Instant FIXED_NOW = Instant.parse("2026-12-15T01:00:00Z");

    @Mock
    private UserRepository userRepository;

    @Mock
    private OrganizationRepository organizationRepository;

    @Mock
    private AuditEventService auditEventService;

    private PasswordEncoder passwordEncoder;
    private JwtService jwtService;
    private AuthService authService;

    private UUID userId;
    private UUID orgId;
    private UUID deptId;
    private UserEntity activeUser;
    private OrganizationEntity activeOrg;

    @BeforeEach
    void setUp() {
        passwordEncoder = new BCryptPasswordEncoder(4);
        Clock fixedClock = Clock.fixed(FIXED_NOW, ZoneOffset.UTC);
        jwtService = new JwtService(new JwtProperties(TEST_SECRET, 1_800_000L, 604_800_000L), fixedClock);
        authService = new AuthService(
                userRepository,
                organizationRepository,
                passwordEncoder,
                jwtService,
                auditEventService,
                fixedClock
        );

        userId = UUID.fromString("55555555-5555-5555-5555-555555555501");
        orgId = UUID.fromString("22222222-2222-2222-2222-222222222201");
        deptId = UUID.fromString("44444444-4444-4444-4444-444444444401");

        activeUser = new UserEntity();
        activeUser.setId(userId);
        activeUser.setOrgId(orgId);
        activeUser.setEmail("admin@alpha.vn");
        activeUser.setFullName("Nguyễn Minh Quân");
        activeUser.setPasswordHash(passwordEncoder.encode("PulseWiki@2026"));
        activeUser.setRole(Role.COMPANY_ADMIN);
        activeUser.setStatus(UserStatus.ACTIVE);
        activeUser.setTokenVersion(1);
        activeUser.setFailedLoginAttempts(0);

        activeOrg = new OrganizationEntity();
        activeOrg.setId(orgId);
        activeOrg.setName("Alpha Tech");
        activeOrg.setSlug("alpha-tech");
        activeOrg.setStatus(OrganizationStatus.ACTIVE);
    }

    @Test
    void login_shouldReturnTokensAndResetFailedAttempts_whenCredentialsValid() {
        activeUser.setFailedLoginAttempts(3);
        when(userRepository.findByEmailIgnoreCase("admin@alpha.vn")).thenReturn(Optional.of(activeUser));
        when(organizationRepository.findById(orgId)).thenReturn(Optional.of(activeOrg));
        when(userRepository.findDepartmentIdsByUserId(userId)).thenReturn(List.of(deptId));
        when(userRepository.save(any(UserEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        AuthTokenResponse res = authService.login(new LoginRequest("  ADMIN@alpha.vn ", "PulseWiki@2026"));

        assertThat(res.accessToken()).isNotBlank();
        assertThat(res.refreshToken()).isNotBlank();
        assertThat(res.tokenType()).isEqualTo("Bearer");
        assertThat(res.expiresIn()).isEqualTo(1800L);
        assertThat(res.user().id()).isEqualTo(userId);
        assertThat(res.user().orgId()).isEqualTo(orgId);
        assertThat(res.user().role()).isEqualTo(Role.COMPANY_ADMIN);
        assertThat(res.user().departmentIds()).containsExactly(deptId);
        assertThat(activeUser.getFailedLoginAttempts()).isZero();
        assertThat(activeUser.getLockedUntil()).isNull();

        verify(auditEventService).record(eq(orgId), eq(userId), eq("LOGIN"), eq("USER"), eq(userId), any());
    }

    @Test
    void login_shouldIncrementFailedAttemptsAndThrow401_whenPasswordWrong() {
        when(userRepository.findByEmailIgnoreCase("admin@alpha.vn")).thenReturn(Optional.of(activeUser));
        when(userRepository.save(any(UserEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        assertThatThrownBy(() -> authService.login(new LoginRequest("admin@alpha.vn", "WrongPass@123")))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException apiEx = (ApiException) ex;
                    assertThat(apiEx.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED);
                    assertThat(apiEx.getErrorCode()).isEqualTo("AUTH_INVALID_CREDENTIALS");
                });

        assertThat(activeUser.getFailedLoginAttempts()).isEqualTo(1);
        assertThat(activeUser.getLockedUntil()).isNull();
    }

    @Test
    void login_shouldLockAccountFor15MinutesOnFifthConsecutiveFailure() {
        activeUser.setFailedLoginAttempts(4);
        when(userRepository.findByEmailIgnoreCase("admin@alpha.vn")).thenReturn(Optional.of(activeUser));
        when(userRepository.save(any(UserEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        assertThatThrownBy(() -> authService.login(new LoginRequest("admin@alpha.vn", "WrongPass@123")))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException apiEx = (ApiException) ex;
                    assertThat(apiEx.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(apiEx.getErrorCode()).isEqualTo("AUTH_ACCOUNT_LOCKED");
                    assertThat(apiEx.getDetails()).isInstanceOf(Map.class);
                    @SuppressWarnings("unchecked")
                    Map<String, Object> details = (Map<String, Object>) apiEx.getDetails();
                    assertThat(details.get("lockedUntil")).isEqualTo(FIXED_NOW.plus(15, ChronoUnit.MINUTES).toString());
                });

        assertThat(activeUser.getFailedLoginAttempts()).isEqualTo(5);
        assertThat(activeUser.getLockedUntil()).isEqualTo(FIXED_NOW.plus(15, ChronoUnit.MINUTES));
        verify(auditEventService).record(eq(orgId), eq(userId), eq("LOGIN_LOCKED"), eq("USER"), eq(userId), any());
    }

    @Test
    void login_shouldReject403Locked_whenAccountCurrentlyLockedEvenWithCorrectPassword() {
        activeUser.setFailedLoginAttempts(5);
        activeUser.setLockedUntil(FIXED_NOW.plus(10, ChronoUnit.MINUTES));
        when(userRepository.findByEmailIgnoreCase("admin@alpha.vn")).thenReturn(Optional.of(activeUser));

        assertThatThrownBy(() -> authService.login(new LoginRequest("admin@alpha.vn", "PulseWiki@2026")))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException apiEx = (ApiException) ex;
                    assertThat(apiEx.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(apiEx.getErrorCode()).isEqualTo("AUTH_ACCOUNT_LOCKED");
                });
    }

    @Test
    void login_shouldUnlockAndSucceed_after15MinuteLockExpires() {
        activeUser.setFailedLoginAttempts(5);
        activeUser.setLockedUntil(FIXED_NOW.minus(1, ChronoUnit.MINUTES));
        when(userRepository.findByEmailIgnoreCase("admin@alpha.vn")).thenReturn(Optional.of(activeUser));
        when(organizationRepository.findById(orgId)).thenReturn(Optional.of(activeOrg));
        when(userRepository.findDepartmentIdsByUserId(userId)).thenReturn(List.of(deptId));
        when(userRepository.save(any(UserEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        AuthTokenResponse res = authService.login(new LoginRequest("admin@alpha.vn", "PulseWiki@2026"));

        assertThat(res.accessToken()).isNotBlank();
        assertThat(activeUser.getFailedLoginAttempts()).isZero();
        assertThat(activeUser.getLockedUntil()).isNull();
    }

    @Test
    void login_shouldReject403OrgSuspended_whenOrganizationSuspended() {
        activeOrg.setStatus(OrganizationStatus.SUSPENDED);
        when(userRepository.findByEmailIgnoreCase("admin@alpha.vn")).thenReturn(Optional.of(activeUser));
        when(organizationRepository.findById(orgId)).thenReturn(Optional.of(activeOrg));

        assertThatThrownBy(() -> authService.login(new LoginRequest("admin@alpha.vn", "PulseWiki@2026")))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException apiEx = (ApiException) ex;
                    assertThat(apiEx.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(apiEx.getErrorCode()).isEqualTo("ORG_SUSPENDED");
                });
    }

    @Test
    void refresh_shouldIssueFreshTokens_whenRefreshTokenAndVersionValid() {
        String refreshToken = jwtService.generateRefreshToken(userId, orgId, "admin@alpha.vn", Role.COMPANY_ADMIN, 1);
        when(userRepository.findById(userId)).thenReturn(Optional.of(activeUser));
        when(organizationRepository.findById(orgId)).thenReturn(Optional.of(activeOrg));
        when(userRepository.findDepartmentIdsByUserId(userId)).thenReturn(List.of(deptId));

        AuthTokenResponse res = authService.refresh(new RefreshTokenRequest(refreshToken));

        assertThat(res.accessToken()).isNotBlank();
        assertThat(res.refreshToken()).isNotBlank();
        assertThat(res.user().id()).isEqualTo(userId);
    }

    @Test
    void refresh_shouldReject401Revoked_whenTokenVersionIncremented() {
        String oldRefreshToken = jwtService.generateRefreshToken(userId, orgId, "admin@alpha.vn", Role.COMPANY_ADMIN, 1);
        activeUser.setTokenVersion(2);
        when(userRepository.findById(userId)).thenReturn(Optional.of(activeUser));

        assertThatThrownBy(() -> authService.refresh(new RefreshTokenRequest(oldRefreshToken)))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException apiEx = (ApiException) ex;
                    assertThat(apiEx.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED);
                    assertThat(apiEx.getErrorCode()).isEqualTo("AUTH_TOKEN_REVOKED");
                });
    }

    @Test
    void changePassword_shouldUpdateHashAndIncrementTokenVersion() {
        UserPrincipal principal = new UserPrincipal(
                userId, orgId, "admin@alpha.vn", "Nguyễn Minh Quân", Role.COMPANY_ADMIN, 1, Set.of(deptId)
        );
        when(userRepository.findById(userId)).thenReturn(Optional.of(activeUser));
        when(userRepository.save(any(UserEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        ChangePasswordResponse res = authService.changePassword(
                principal,
                new ChangePasswordRequest("PulseWiki@2026", "NewStrongPass@2027")
        );

        assertThat(res.tokenVersion()).isEqualTo(2);
        assertThat(activeUser.getTokenVersion()).isEqualTo(2);
        assertThat(passwordEncoder.matches("NewStrongPass@2027", activeUser.getPasswordHash())).isTrue();
        assertThat(passwordEncoder.matches("PulseWiki@2026", activeUser.getPasswordHash())).isFalse();
        verify(auditEventService).record(eq(orgId), eq(userId), eq("CHANGE_PASSWORD"), eq("USER"), eq(userId), any());
    }

    @Test
    void changePassword_shouldReject400_whenCurrentPasswordDoesNotMatch() {
        UserPrincipal principal = new UserPrincipal(
                userId, orgId, "admin@alpha.vn", "Nguyễn Minh Quân", Role.COMPANY_ADMIN, 1, Set.of(deptId)
        );
        when(userRepository.findById(userId)).thenReturn(Optional.of(activeUser));

        assertThatThrownBy(() -> authService.changePassword(
                principal,
                new ChangePasswordRequest("WrongCurrent@123", "NewStrongPass@2027")
        ))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException apiEx = (ApiException) ex;
                    assertThat(apiEx.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(apiEx.getErrorCode()).isEqualTo("BAD_REQUEST");
                });

        assertThat(activeUser.getTokenVersion()).isEqualTo(1);
    }

    @Test
    void changePassword_shouldReject400_whenNewPasswordSameAsCurrent() {
        UserPrincipal principal = new UserPrincipal(
                userId, orgId, "admin@alpha.vn", "Nguyễn Minh Quân", Role.COMPANY_ADMIN, 1, Set.of(deptId)
        );
        when(userRepository.findById(userId)).thenReturn(Optional.of(activeUser));

        assertThatThrownBy(() -> authService.changePassword(
                principal,
                new ChangePasswordRequest("PulseWiki@2026", "PulseWiki@2026")
        ))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException apiEx = (ApiException) ex;
                    assertThat(apiEx.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(apiEx.getErrorCode()).isEqualTo("BAD_REQUEST");
                });

        assertThat(activeUser.getTokenVersion()).isEqualTo(1);
    }
}
