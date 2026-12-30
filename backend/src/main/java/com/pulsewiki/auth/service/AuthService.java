package com.pulsewiki.auth.service;

import com.pulsewiki.audit.service.AuditEventService;
import com.pulsewiki.auth.dto.request.ChangePasswordRequest;
import com.pulsewiki.auth.dto.request.LoginRequest;
import com.pulsewiki.auth.dto.request.RefreshTokenRequest;
import com.pulsewiki.auth.dto.response.AuthTokenResponse;
import com.pulsewiki.auth.dto.response.ChangePasswordResponse;
import com.pulsewiki.auth.dto.response.UserProfileResponse;
import com.pulsewiki.auth.model.entity.OrganizationEntity;
import com.pulsewiki.auth.model.entity.UserEntity;
import com.pulsewiki.auth.model.enums.OrganizationStatus;
import com.pulsewiki.auth.model.enums.Role;
import com.pulsewiki.auth.model.enums.TokenType;
import com.pulsewiki.auth.model.enums.UserStatus;
import com.pulsewiki.auth.repository.OrganizationRepository;
import com.pulsewiki.auth.repository.UserRepository;
import com.pulsewiki.auth.security.JwtClaims;
import com.pulsewiki.auth.security.JwtService;
import com.pulsewiki.auth.security.UserPrincipal;
import com.pulsewiki.common.exception.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Service
public class AuthService {

    private static final int MAX_FAILED_ATTEMPTS = 5;
    private static final long LOCK_DURATION_MINUTES = 15L;

    private final UserRepository userRepository;
    private final OrganizationRepository organizationRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final AuditEventService auditEventService;
    private final Clock clock;

    public AuthService(
            UserRepository userRepository,
            OrganizationRepository organizationRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService,
            AuditEventService auditEventService,
            Clock clock
    ) {
        this.userRepository = userRepository;
        this.organizationRepository = organizationRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.auditEventService = auditEventService;
        this.clock = clock;
    }

    @Transactional(noRollbackFor = ApiException.class)
    public AuthTokenResponse login(LoginRequest request) {
        String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);
        UserEntity user = userRepository.findByEmailIgnoreCase(normalizedEmail)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.UNAUTHORIZED,
                        "AUTH_INVALID_CREDENTIALS",
                        "Email hoặc mật khẩu không chính xác."
                ));

        Instant now = clock.instant();
        if (user.getLockedUntil() != null && user.getLockedUntil().isAfter(now)) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "AUTH_ACCOUNT_LOCKED",
                    "Tài khoản đang bị khóa tạm thời do nhập sai mật khẩu quá 5 lần.",
                    Map.of("lockedUntil", user.getLockedUntil().toString())
            );
        }

        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new ApiException(
                    HttpStatus.UNAUTHORIZED,
                    "AUTH_TOKEN_REVOKED",
                    "Tài khoản đã bị vô hiệu hóa hoặc chưa được kích hoạt."
            );
        }

        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            handleFailedLogin(user, now);
        }

        ensureOrganizationActive(user);

        if (user.getFailedLoginAttempts() > 0 || user.getLockedUntil() != null) {
            user.setFailedLoginAttempts(0);
            user.setLockedUntil(null);
            userRepository.save(user);
        }

        auditEventService.record(
                user.getOrgId(),
                user.getId(),
                "LOGIN",
                "USER",
                user.getId(),
                Map.of("role", user.getRole().name())
        );

        return issueTokens(user);
    }

    @Transactional(readOnly = true)
    public AuthTokenResponse refresh(RefreshTokenRequest request) {
        JwtClaims claims = jwtService.parseAndValidate(request.refreshToken(), TokenType.REFRESH);

        UserEntity user = userRepository.findById(claims.userId())
                .orElseThrow(() -> new ApiException(
                        HttpStatus.UNAUTHORIZED,
                        "AUTH_TOKEN_REVOKED",
                        "Phiên đăng nhập đã bị thu hồi."
                ));

        if (user.getStatus() != UserStatus.ACTIVE || user.getTokenVersion() != claims.tokenVersion()) {
            throw new ApiException(
                    HttpStatus.UNAUTHORIZED,
                    "AUTH_TOKEN_REVOKED",
                    "Phiên đăng nhập đã bị thu hồi hoặc tài khoản đã bị vô hiệu hóa."
            );
        }

        ensureOrganizationActive(user);

        return issueTokens(user);
    }

    @Transactional
    public ChangePasswordResponse changePassword(UserPrincipal principal, ChangePasswordRequest request) {
        UserEntity user = userRepository.findById(principal.userId())
                .orElseThrow(() -> new ApiException(
                        HttpStatus.UNAUTHORIZED,
                        "AUTH_TOKEN_REVOKED",
                        "Tài khoản không tồn tại."
                ));

        if (!passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "BAD_REQUEST",
                    "Mật khẩu hiện tại không chính xác."
            );
        }

        if (passwordEncoder.matches(request.newPassword(), user.getPasswordHash())) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "BAD_REQUEST",
                    "Mật khẩu mới không được trùng với mật khẩu hiện tại."
            );
        }

        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        user.setTokenVersion(user.getTokenVersion() + 1);
        userRepository.save(user);

        auditEventService.record(
                user.getOrgId(),
                user.getId(),
                "CHANGE_PASSWORD",
                "USER",
                user.getId(),
                Map.of("tokenVersion", user.getTokenVersion())
        );

        return new ChangePasswordResponse(
                "Đổi mật khẩu thành công. Toàn bộ phiên đăng nhập trước đó đã bị thu hồi.",
                user.getTokenVersion()
        );
    }

    public UserProfileResponse getCurrentProfile(UserPrincipal principal) {
        String avatarUrl = userRepository.findById(principal.userId())
                .map(UserEntity::getAvatarUrl)
                .orElse(null);
        return new UserProfileResponse(
                principal.userId(),
                principal.orgId(),
                principal.email(),
                principal.fullName(),
                principal.role(),
                List.copyOf(principal.departmentIds()),
                avatarUrl
        );
    }

    private void handleFailedLogin(UserEntity user, Instant now) {
        int currentAttempts = (user.getLockedUntil() != null && !user.getLockedUntil().isAfter(now))
                ? 0
                : user.getFailedLoginAttempts();
        int updatedAttempts = currentAttempts + 1;
        user.setFailedLoginAttempts(updatedAttempts);

        if (updatedAttempts >= MAX_FAILED_ATTEMPTS) {
            Instant lockUntil = now.plus(LOCK_DURATION_MINUTES, ChronoUnit.MINUTES);
            user.setLockedUntil(lockUntil);
            userRepository.save(user);

            auditEventService.record(
                    user.getOrgId(),
                    user.getId(),
                    "LOGIN_LOCKED",
                    "USER",
                    user.getId(),
                    Map.of("failedAttempts", updatedAttempts, "lockedUntil", lockUntil.toString())
            );

            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "AUTH_ACCOUNT_LOCKED",
                    "Tài khoản bị khóa tạm thời 15 phút do nhập sai mật khẩu 5 lần liên tiếp.",
                    Map.of("lockedUntil", lockUntil.toString())
            );
        }

        user.setLockedUntil(null);
        userRepository.save(user);

        auditEventService.record(
                user.getOrgId(),
                user.getId(),
                "LOGIN_FAILED",
                "USER",
                user.getId(),
                Map.of("failedAttempts", updatedAttempts)
        );

        throw new ApiException(
                HttpStatus.UNAUTHORIZED,
                "AUTH_INVALID_CREDENTIALS",
                "Email hoặc mật khẩu không chính xác."
        );
    }

    private void ensureOrganizationActive(UserEntity user) {
        if (user.getRole() == Role.SYSTEM_ADMIN) {
            return;
        }
        if (user.getOrgId() == null) {
            throw new ApiException(HttpStatus.FORBIDDEN, "ORG_SUSPENDED", "Không gian công ty không hợp lệ.");
        }
        OrganizationEntity org = organizationRepository.findById(user.getOrgId())
                .orElseThrow(() -> new ApiException(
                        HttpStatus.FORBIDDEN,
                        "ORG_SUSPENDED",
                        "Không gian công ty không tồn tại hoặc đã bị tạm ngưng."
                ));
        if (org.getStatus() != OrganizationStatus.ACTIVE) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "ORG_SUSPENDED",
                    "Không gian công ty đang bị tạm ngưng hoạt động."
            );
        }
    }

    private AuthTokenResponse issueTokens(UserEntity user) {
        String accessToken = jwtService.generateAccessToken(
                user.getId(),
                user.getOrgId(),
                user.getEmail(),
                user.getRole(),
                user.getTokenVersion()
        );
        String refreshToken = jwtService.generateRefreshToken(
                user.getId(),
                user.getOrgId(),
                user.getEmail(),
                user.getRole(),
                user.getTokenVersion()
        );
        List<UUID> departmentIds = user.getRole() == Role.SYSTEM_ADMIN
                ? List.of()
                : userRepository.findDepartmentIdsByUserId(user.getId());

        UserProfileResponse profile = new UserProfileResponse(
                user.getId(),
                user.getOrgId(),
                user.getEmail(),
                user.getFullName(),
                user.getRole(),
                departmentIds,
                user.getAvatarUrl()
        );

        return new AuthTokenResponse(
                accessToken,
                refreshToken,
                "Bearer",
                jwtService.getAccessExpirationSeconds(),
                profile
        );
    }
}
