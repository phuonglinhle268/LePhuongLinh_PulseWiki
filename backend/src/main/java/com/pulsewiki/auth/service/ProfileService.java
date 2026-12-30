package com.pulsewiki.auth.service;

import com.pulsewiki.audit.service.AuditEventService;
import com.pulsewiki.auth.dto.request.UpdateProfileRequest;
import com.pulsewiki.auth.dto.response.ProfileResponse;
import com.pulsewiki.auth.dto.response.RevokeSessionsResponse;
import com.pulsewiki.auth.model.entity.OrganizationEntity;
import com.pulsewiki.auth.model.entity.UserEntity;
import com.pulsewiki.auth.model.enums.UserStatus;
import com.pulsewiki.auth.repository.DepartmentRepository;
import com.pulsewiki.auth.repository.OrganizationRepository;
import com.pulsewiki.auth.repository.UserRepository;
import com.pulsewiki.auth.security.UserPrincipal;
import com.pulsewiki.common.exception.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Dịch vụ quản lý Hồ sơ Cá nhân và Thu hồi phiên đăng nhập cho mọi vai trò (KAN-161).
 *
 * <p>Quy tắc bảo mật:
 * - Luôn đọc định danh người dùng từ {@link UserPrincipal} trong {@code SecurityContext} (BR-SEC-01).
 * - Chỉ cho phép cập nhật {@code fullName}; không bao giờ cho phép tự sửa {@code role}, {@code orgId}, {@code status} hay phòng ban.
 * - Ghi nhận Audit Log sạch PII (UC-20) khi cập nhật hồ sơ hoặc thu hồi phiên (BR-CONS-04).
 */
@Service
public class ProfileService {

    private final UserRepository userRepository;
    private final OrganizationRepository organizationRepository;
    private final DepartmentRepository departmentRepository;
    private final AuditEventService auditEventService;

    public ProfileService(
            UserRepository userRepository,
            OrganizationRepository organizationRepository,
            DepartmentRepository departmentRepository,
            AuditEventService auditEventService
    ) {
        this.userRepository = userRepository;
        this.organizationRepository = organizationRepository;
        this.departmentRepository = departmentRepository;
        this.auditEventService = auditEventService;
    }

    /**
     * Lấy thông tin hồ sơ cá nhân mới nhất từ cơ sở dữ liệu (bao gồm tên tổ chức và phòng ban).
     */
    @Transactional(readOnly = true)
    public ProfileResponse getProfile(UserPrincipal principal) {
        UserEntity user = loadActiveUser(principal);
        return toProfileResponse(user);
    }

    /**
     * Cập nhật họ tên hiển thị của chính người dùng đang đăng nhập.
     */
    @Transactional
    public ProfileResponse updateProfile(UserPrincipal principal, UpdateProfileRequest request) {
        UserEntity user = loadActiveUser(principal);
        String normalizedFullName = request.fullName() == null
                ? ""
                : request.fullName().trim().replaceAll("\\s+", " ");

        if (normalizedFullName.length() < 2 || normalizedFullName.length() > 150) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_ERROR",
                    "Họ và tên phải từ 2 đến 150 ký tự."
            );
        }

        user.setFullName(normalizedFullName);
        user = userRepository.save(user);

        // Chỉ ghi tên trường thay đổi, tuyệt đối không ghi raw PII vào metadata audit_logs
        auditEventService.record(
                user.getOrgId(),
                user.getId(),
                "UPDATE_PROFILE",
                "USER",
                user.getId(),
                Map.of("updatedFields", List.of("fullName"))
        );

        return toProfileResponse(user);
    }

    /**
     * Thu hồi toàn bộ phiên đăng nhập hiện có bằng cách tăng {@code token_version + 1} (BR-CONS-04).
     */
    @Transactional
    public RevokeSessionsResponse revokeAllSessions(UserPrincipal principal) {
        UserEntity user = loadActiveUser(principal);
        int nextVersion = user.getTokenVersion() + 1;
        user.setTokenVersion(nextVersion);
        userRepository.save(user);

        auditEventService.record(
                user.getOrgId(),
                user.getId(),
                "REVOKE_SESSIONS",
                "USER",
                user.getId(),
                Map.of("tokenVersion", nextVersion)
        );

        return new RevokeSessionsResponse(
                "Đã thu hồi toàn bộ phiên đăng nhập trên các thiết bị khác.",
                nextVersion
        );
    }

    private UserEntity loadActiveUser(UserPrincipal principal) {
        if (principal == null || principal.userId() == null) {
            throw new ApiException(
                    HttpStatus.UNAUTHORIZED,
                    "AUTH_TOKEN_REVOKED",
                    "Phiên đăng nhập không hợp lệ."
            );
        }
        UserEntity user = userRepository.findById(principal.userId())
                .orElseThrow(() -> new ApiException(
                        HttpStatus.UNAUTHORIZED,
                        "AUTH_TOKEN_REVOKED",
                        "Tài khoản không tồn tại hoặc đã bị vô hiệu hóa."
                ));
        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new ApiException(
                    HttpStatus.UNAUTHORIZED,
                    "AUTH_TOKEN_REVOKED",
                    "Tài khoản đã bị vô hiệu hóa hoặc chưa được kích hoạt."
            );
        }
        return user;
    }

    private ProfileResponse toProfileResponse(UserEntity user) {
        String orgName = null;
        String orgSlug = null;
        if (user.getOrgId() != null) {
            OrganizationEntity org = organizationRepository.findById(user.getOrgId()).orElse(null);
            if (org != null) {
                orgName = org.getName();
                orgSlug = org.getSlug();
            }
        }

        List<UUID> deptIds = userRepository.findDepartmentIdsByUserId(user.getId());
        List<ProfileResponse.DepartmentSummary> departments = (user.getOrgId() != null && !deptIds.isEmpty())
                ? departmentRepository.findByOrgIdAndIdInAndDeletedAtIsNull(user.getOrgId(), deptIds).stream()
                        .map(d -> new ProfileResponse.DepartmentSummary(d.getId(), d.getName()))
                        .toList()
                : List.of();

        return new ProfileResponse(
                user.getId(),
                user.getOrgId(),
                orgName,
                orgSlug,
                user.getEmail(),
                user.getFullName(),
                user.getRole(),
                user.getStatus(),
                user.getTokenVersion(),
                departments,
                user.getCreatedAt()
        );
    }
}
