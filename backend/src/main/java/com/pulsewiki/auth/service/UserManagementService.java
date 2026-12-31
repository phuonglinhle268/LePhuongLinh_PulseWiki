package com.pulsewiki.auth.service;

import com.pulsewiki.audit.service.AuditEventService;
import com.pulsewiki.auth.dto.request.CreateUserRequest;
import com.pulsewiki.auth.dto.request.OffboardUserRequest;
import com.pulsewiki.auth.dto.request.UpdateUserRequest;
import com.pulsewiki.auth.dto.response.OffboardUserResponse;
import com.pulsewiki.auth.dto.response.UserMemberResponse;
import com.pulsewiki.auth.model.entity.DepartmentEntity;
import com.pulsewiki.auth.model.entity.UserEntity;
import com.pulsewiki.auth.model.enums.Role;
import com.pulsewiki.auth.model.enums.UserStatus;
import com.pulsewiki.auth.repository.DepartmentRepository;
import com.pulsewiki.auth.repository.UserRepository;
import com.pulsewiki.auth.security.UserPrincipal;
import com.pulsewiki.billing.dto.response.OrgQuotaLimits;
import com.pulsewiki.billing.service.OrgQuotaService;
import com.pulsewiki.common.exception.ApiException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
public class UserManagementService {

    private final UserRepository userRepository;
    private final DepartmentRepository departmentRepository;
    private final OrgQuotaService orgQuotaService;
    private final PasswordEncoder passwordEncoder;
    private final AuditEventService auditEventService;
    private final JdbcTemplate jdbcTemplate;

    public UserManagementService(
            UserRepository userRepository,
            DepartmentRepository departmentRepository,
            OrgQuotaService orgQuotaService,
            PasswordEncoder passwordEncoder,
            AuditEventService auditEventService
    ) {
        this(userRepository, departmentRepository, orgQuotaService, passwordEncoder, auditEventService, null);
    }

    @Autowired
    public UserManagementService(
            UserRepository userRepository,
            DepartmentRepository departmentRepository,
            OrgQuotaService orgQuotaService,
            PasswordEncoder passwordEncoder,
            AuditEventService auditEventService,
            JdbcTemplate jdbcTemplate
    ) {
        this.userRepository = userRepository;
        this.departmentRepository = departmentRepository;
        this.orgQuotaService = orgQuotaService;
        this.passwordEncoder = passwordEncoder;
        this.auditEventService = auditEventService;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional(readOnly = true)
    public List<UserMemberResponse> listUsers(UserPrincipal principal) {
        UUID orgId = requireOrgId(principal);
        return userRepository.findByOrgIdOrderByCreatedAtDesc(orgId).stream()
                .map(u -> toResponse(u, userRepository.findDepartmentIdsByUserId(u.getId())))
                .toList();
    }

    @Transactional
    public UserMemberResponse createUser(UserPrincipal principal, CreateUserRequest request) {
        UUID orgId = requireOrgId(principal);
        if (request.role() == Role.SYSTEM_ADMIN) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "BAD_REQUEST",
                    "Không được phép gán vai trò SYSTEM_ADMIN cho nhân sự công ty."
            );
        }

        String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);
        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "RESOURCE_ALREADY_EXISTS",
                    "Email đã được sử dụng trong hệ thống."
            );
        }

        ensureMemberQuotaAvailable(orgId);

        Set<UUID> validDeptIds = validateDepartmentsBelongToOrg(orgId, request.departmentIds());

        UserEntity user = new UserEntity();
        user.setOrgId(orgId);
        user.setEmail(normalizedEmail);
        user.setFullName(request.fullName().trim().replaceAll("\\s+", " "));
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setRole(request.role());
        user.setStatus(UserStatus.ACTIVE);
        user.setTokenVersion(1);
        user = userRepository.save(user);

        for (UUID deptId : validDeptIds) {
            userRepository.addUserToDepartment(user.getId(), deptId);
        }

        auditEventService.record(
                orgId,
                principal.userId(),
                "CREATE_USER",
                "USER",
                user.getId(),
                Map.of("role", user.getRole().name(), "departmentCount", validDeptIds.size())
        );

        return toResponse(user, List.copyOf(validDeptIds));
    }

    @Transactional
    public UserMemberResponse updateUser(UserPrincipal principal, UUID targetUserId, UpdateUserRequest request) {
        UUID orgId = requireOrgId(principal);
        UserEntity target = userRepository.findByIdAndOrgId(targetUserId, orgId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "RESOURCE_NOT_FOUND",
                        "Không tìm thấy nhân sự trong công ty."
                ));

        if (request.role() == Role.SYSTEM_ADMIN) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "BAD_REQUEST",
                    "Không được phép gán vai trò SYSTEM_ADMIN cho nhân sự công ty."
            );
        }

        if (request.status() == UserStatus.PENDING_APPROVAL) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "BAD_REQUEST",
                    "Trạng thái cập nhật chỉ chấp nhận ACTIVE hoặc DEACTIVATED."
            );
        }

        Role newRole = request.role() != null ? request.role() : target.getRole();
        UserStatus newStatus = request.status() != null ? request.status() : target.getStatus();

        boolean losingCompanyAdminAccess = target.getRole() == Role.COMPANY_ADMIN
                && target.getStatus() == UserStatus.ACTIVE
                && (newRole != Role.COMPANY_ADMIN || newStatus != UserStatus.ACTIVE);
        if (losingCompanyAdminAccess) {
            long activeAdmins = userRepository.countByOrgIdAndRoleAndStatus(orgId, Role.COMPANY_ADMIN, UserStatus.ACTIVE);
            if (activeAdmins <= 1) {
                throw new ApiException(
                        HttpStatus.BAD_REQUEST,
                        "BAD_REQUEST",
                        "Không thể hạ quyền hoặc khóa Quản trị viên công ty hoạt động duy nhất."
                );
            }
        }

        boolean reactivating = target.getStatus() != UserStatus.ACTIVE && newStatus == UserStatus.ACTIVE;
        if (reactivating) {
            ensureMemberQuotaAvailable(orgId);
        }

        boolean securityChanged = false;

        if (request.departmentIds() != null) {
            if (request.departmentIds().isEmpty()) {
                throw new ApiException(
                        HttpStatus.BAD_REQUEST,
                        "BAD_REQUEST",
                        "Nhân sự phải thuộc ít nhất 1 phòng ban cố định."
                );
            }
            Set<UUID> validDeptIds = validateDepartmentsBelongToOrg(orgId, request.departmentIds());
            userRepository.deleteUserDepartments(target.getId());
            for (UUID deptId : validDeptIds) {
                userRepository.addUserToDepartment(target.getId(), deptId);
            }
            securityChanged = true;
        }

        if (newRole != target.getRole()) {
            target.setRole(newRole);
            securityChanged = true;
        }

        long reassignedDocumentCount = 0L;
        boolean deactivating = target.getStatus() != UserStatus.DEACTIVATED && newStatus == UserStatus.DEACTIVATED;
        if (deactivating) {
            reassignedDocumentCount = handleOffboardingDocuments(orgId, target, request.resolvedHandoverUserId());
            userRepository.deleteUserDocumentAcls(target.getId());
            target.setStatus(UserStatus.DEACTIVATED);
            securityChanged = true;
        } else if (newStatus != target.getStatus()) {
            target.setStatus(newStatus);
            securityChanged = true;
        }

        if (securityChanged) {
            target.setTokenVersion(target.getTokenVersion() + 1);
            target = userRepository.save(target);

            String auditAction = deactivating ? "DEACTIVATE_USER" : "UPDATE_USER_ACCESS";
            auditEventService.record(
                    orgId,
                    principal.userId(),
                    auditAction,
                    "USER",
                    target.getId(),
                    Map.of(
                            "role", target.getRole().name(),
                            "status", target.getStatus().name(),
                            "tokenVersion", target.getTokenVersion(),
                            "reassignedDocumentCount", reassignedDocumentCount
                    )
            );

            if (!deactivating && jdbcTemplate != null && !target.getId().equals(principal.userId())) {
                jdbcTemplate.update(
                        """
                        INSERT INTO notifications (id, org_id, recipient_id, type, title, target_id, is_read)
                        VALUES (gen_random_uuid(), ?, ?, 'ROLE_UPDATED', 'Vai trò hoặc phòng ban của bạn vừa được quản trị viên cập nhật', ?, FALSE)
                        """,
                        orgId,
                        target.getId(),
                        target.getId()
                );
            }
        }

        List<UUID> currentDepts = userRepository.findDepartmentIdsByUserId(target.getId());
        return toResponse(target, currentDepts);
    }

    /**
     * Vô hiệu hóa nhân sự (Offboarding) và bàn giao hàng loạt tài liệu đang sở hữu (KAN-166 / UC-03).
     */
    @Transactional
    public OffboardUserResponse offboardUser(
            UserPrincipal principal,
            UUID targetUserId,
            OffboardUserRequest request
    ) {
        UUID orgId = requireOrgId(principal);
        UserEntity target = userRepository.findByIdAndOrgId(targetUserId, orgId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "RESOURCE_NOT_FOUND",
                        "Không tìm thấy nhân sự trong công ty."
                ));

        if (target.getStatus() == UserStatus.DEACTIVATED) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "RESOURCE_CONFLICT",
                    "Nhân sự này đã bị vô hiệu hóa trước đó."
            );
        }

        if (target.getRole() == Role.COMPANY_ADMIN && target.getStatus() == UserStatus.ACTIVE) {
            long activeAdmins = userRepository.countByOrgIdAndRoleAndStatus(orgId, Role.COMPANY_ADMIN, UserStatus.ACTIVE);
            if (activeAdmins <= 1) {
                throw new ApiException(
                        HttpStatus.BAD_REQUEST,
                        "BAD_REQUEST",
                        "Không thể vô hiệu hóa Quản trị viên công ty hoạt động duy nhất."
                );
            }
        }

        UUID handoverToUserId = request == null ? null : request.handoverToUserId();
        long reassignedCount = handleOffboardingDocuments(orgId, target, handoverToUserId);
        userRepository.deleteUserDocumentAcls(target.getId());
        target.setStatus(UserStatus.DEACTIVATED);
        target.setTokenVersion(target.getTokenVersion() + 1);
        target = userRepository.save(target);

        auditEventService.record(
                orgId,
                principal.userId(),
                "DEACTIVATE_USER",
                "USER",
                target.getId(),
                Map.of(
                        "role", target.getRole().name(),
                        "status", target.getStatus().name(),
                        "tokenVersion", target.getTokenVersion(),
                        "reassignedDocumentCount", reassignedCount
                )
        );

        List<UUID> currentDepts = userRepository.findDepartmentIdsByUserId(target.getId());
        String msg = reassignedCount > 0
                ? "Đã vô hiệu hóa nhân sự và bàn giao " + reassignedCount + " tài liệu thành công."
                : "Đã vô hiệu hóa nhân sự thành công.";
        return new OffboardUserResponse(toResponse(target, currentDepts), reassignedCount, msg);
    }

    private long handleOffboardingDocuments(UUID orgId, UserEntity target, UUID reassignOwnerId) {
        long ownedDocs = userRepository.countActiveOwnedDocuments(orgId, target.getId());
        if (ownedDocs <= 0) {
            return 0L;
        }
        if (reassignOwnerId == null) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "BAD_REQUEST",
                    "Nhân sự đang sở hữu tài liệu. Vui lòng chỉ định người nhận bàn giao trước khi vô hiệu hóa.",
                    Map.of("ownedDocumentCount", ownedDocs)
            );
        }
        if (reassignOwnerId.equals(target.getId())) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "BAD_REQUEST",
                    "Không thể bàn giao tài liệu cho chính tài khoản đang bị vô hiệu hóa."
            );
        }
        UserEntity newOwner = userRepository.findByIdAndOrgId(reassignOwnerId, orgId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "RESOURCE_NOT_FOUND",
                        "Không tìm thấy người nhận bàn giao tài liệu trong công ty."
                ));
        if (newOwner.getStatus() != UserStatus.ACTIVE
                || (newOwner.getRole() != Role.COMPANY_ADMIN && newOwner.getRole() != Role.DOC_OWNER)) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "BAD_REQUEST",
                    "Người nhận bàn giao phải đang hoạt động và có vai trò COMPANY_ADMIN hoặc DOC_OWNER."
            );
        }
        return userRepository.reassignOwnedDocuments(orgId, target.getId(), newOwner.getId());
    }

    private void ensureMemberQuotaAvailable(UUID orgId) {
        OrgQuotaLimits limits = orgQuotaService.getQuotaLimits(orgId);
        long activeMembers = userRepository.countByOrgIdAndStatus(orgId, UserStatus.ACTIVE);
        if (activeMembers >= limits.maxMembers()) {
            throw new ApiException(
                    HttpStatus.TOO_MANY_REQUESTS,
                    "QUOTA_EXCEEDED",
                    "Công ty đã đạt trần số lượng thành viên của gói " + limits.planCode() + ".",
                    Map.of(
                            "quotaType", "MEMBERS",
                            "limit", limits.maxMembers(),
                            "used", activeMembers
                    )
            );
        }
    }

    private Set<UUID> validateDepartmentsBelongToOrg(UUID orgId, List<UUID> requestedIds) {
        Set<UUID> uniqueIds = new LinkedHashSet<>(requestedIds);
        List<DepartmentEntity> found = departmentRepository.findByOrgIdAndIdInAndDeletedAtIsNull(orgId, uniqueIds);
        if (found.size() != uniqueIds.size()) {
            throw new ApiException(
                    HttpStatus.NOT_FOUND,
                    "RESOURCE_NOT_FOUND",
                    "Một hoặc nhiều phòng ban không tồn tại trong công ty."
            );
        }
        return uniqueIds;
    }

    private UUID requireOrgId(UserPrincipal principal) {
        if (principal.isSystemAdmin() || principal.orgId() == null) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "AUTH_FORBIDDEN",
                    "Tài khoản quản trị nền tảng không được quản lý nhân sự nội bộ công ty."
            );
        }
        return principal.orgId();
    }

    private UserMemberResponse toResponse(UserEntity u, List<UUID> departmentIds) {
        long ownedDocumentCount = u.getOrgId() == null
                ? 0L
                : userRepository.countActiveOwnedDocuments(u.getOrgId(), u.getId());
        return new UserMemberResponse(
                u.getId(),
                u.getOrgId(),
                u.getEmail(),
                u.getFullName(),
                u.getRole(),
                u.getStatus(),
                departmentIds,
                u.getCreatedAt(),
                ownedDocumentCount
        );
    }
}
