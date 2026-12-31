package com.pulsewiki.auth.service;

import com.pulsewiki.audit.service.AuditEventService;
import com.pulsewiki.auth.dto.request.ApproveJoinRequestBody;
import com.pulsewiki.auth.dto.request.JoinRequestCreateRequest;
import com.pulsewiki.auth.dto.request.RejectJoinRequestBody;
import com.pulsewiki.auth.dto.response.JoinRequestResponse;
import com.pulsewiki.auth.dto.response.UserMemberResponse;
import com.pulsewiki.auth.model.entity.DepartmentEntity;
import com.pulsewiki.auth.model.entity.JoinRequestEntity;
import com.pulsewiki.auth.model.entity.OrganizationEntity;
import com.pulsewiki.auth.model.entity.UserEntity;
import com.pulsewiki.auth.model.enums.JoinRequestStatus;
import com.pulsewiki.auth.model.enums.OrganizationStatus;
import com.pulsewiki.auth.model.enums.Role;
import com.pulsewiki.auth.model.enums.UserStatus;
import com.pulsewiki.auth.repository.DepartmentRepository;
import com.pulsewiki.auth.repository.JoinRequestRepository;
import com.pulsewiki.auth.repository.OrganizationRepository;
import com.pulsewiki.auth.repository.UserRepository;
import com.pulsewiki.auth.security.UserPrincipal;
import com.pulsewiki.billing.dto.response.OrgQuotaLimits;
import com.pulsewiki.billing.service.OrgQuotaService;
import com.pulsewiki.common.exception.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Dịch vụ xử lý luồng nhân viên xin gia nhập công ty bằng mã mời (JOIN_REQUEST — UC-00 / KAN-167).
 */
@Service
public class JoinRequestService {

    private final JoinRequestRepository joinRequestRepository;
    private final OrganizationRepository organizationRepository;
    private final UserRepository userRepository;
    private final DepartmentRepository departmentRepository;
    private final OrgQuotaService orgQuotaService;
    private final PasswordEncoder passwordEncoder;
    private final AuditEventService auditEventService;
    private final JdbcTemplate jdbcTemplate;

    public JoinRequestService(
            JoinRequestRepository joinRequestRepository,
            OrganizationRepository organizationRepository,
            UserRepository userRepository,
            DepartmentRepository departmentRepository,
            OrgQuotaService orgQuotaService,
            PasswordEncoder passwordEncoder,
            AuditEventService auditEventService,
            JdbcTemplate jdbcTemplate
    ) {
        this.joinRequestRepository = joinRequestRepository;
        this.organizationRepository = organizationRepository;
        this.userRepository = userRepository;
        this.departmentRepository = departmentRepository;
        this.orgQuotaService = orgQuotaService;
        this.passwordEncoder = passwordEncoder;
        this.auditEventService = auditEventService;
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * Nhân viên mới gửi yêu cầu gia nhập công ty theo mã mời công khai ({@code POST /api/v1/auth/join-request}).
     */
    @Transactional
    public JoinRequestResponse submitJoinRequest(JoinRequestCreateRequest request) {
        String code = request.inviteCode().trim();
        OrganizationEntity org = organizationRepository.findByJoinCodeIgnoreCase(code)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "RESOURCE_NOT_FOUND",
                        "Mã mời công ty không hợp lệ hoặc không tồn tại."
                ));

        if (org.getStatus() != OrganizationStatus.ACTIVE) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "ORG_SUSPENDED",
                    "Không gian công ty đang bị tạm ngưng hoạt động."
            );
        }

        String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);
        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "RESOURCE_ALREADY_EXISTS",
                    "Email này đã có tài khoản trong hệ thống."
            );
        }

        if (joinRequestRepository.existsByOrgIdAndEmailIgnoreCaseAndStatus(
                org.getId(), normalizedEmail, JoinRequestStatus.PENDING)) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "RESOURCE_ALREADY_EXISTS",
                    "Email này đã gửi yêu cầu gia nhập và đang chờ quản trị viên duyệt."
            );
        }

        JoinRequestEntity entity = new JoinRequestEntity();
        entity.setOrgId(org.getId());
        entity.setEmail(normalizedEmail);
        entity.setFullName(request.fullName().trim().replaceAll("\\s+", " "));
        entity.setPasswordHash(passwordEncoder.encode(request.password()));
        entity.setNote(request.note() == null ? null : request.note().trim());
        entity.setStatus(JoinRequestStatus.PENDING);
        entity = joinRequestRepository.save(entity);

        auditEventService.record(
                org.getId(),
                null,
                "SUBMIT_JOIN_REQUEST",
                "JOIN_REQUEST",
                entity.getId(),
                Map.of("status", entity.getStatus().name())
        );

        notifyCompanyAdminsNewJoinRequest(org.getId(), entity);

        return toResponse(entity, org.getName());
    }

    private void notifyCompanyAdminsNewJoinRequest(UUID orgId, JoinRequestEntity entity) {
        List<UUID> adminIds = jdbcTemplate.queryForList(
                "SELECT id FROM users WHERE org_id = ? AND role = 'COMPANY_ADMIN' AND status = 'ACTIVE'",
                UUID.class,
                orgId
        );
        String notifTitle = "Yêu cầu gia nhập mới từ " + entity.getFullName();
        for (UUID adminId : adminIds) {
            jdbcTemplate.update(
                    """
                    INSERT INTO notifications (id, org_id, recipient_id, type, title, target_id, is_read)
                    VALUES (gen_random_uuid(), ?, ?, 'JOIN_REQUEST', ?, ?, FALSE)
                    """,
                    orgId,
                    adminId,
                    notifTitle,
                    entity.getId()
            );
        }
    }

    /**
     * Lấy danh sách yêu cầu gia nhập của công ty ({@code COMPANY_ADMIN}).
     */
    @Transactional(readOnly = true)
    public List<JoinRequestResponse> listJoinRequests(UserPrincipal principal, JoinRequestStatus status) {
        UUID orgId = requireCompanyAdminOrgId(principal);
        OrganizationEntity org = organizationRepository.findById(orgId).orElse(null);
        String orgName = org == null ? null : org.getName();

        List<JoinRequestEntity> list = status == null
                ? joinRequestRepository.findByOrgIdOrderByCreatedAtDesc(orgId)
                : joinRequestRepository.findByOrgIdAndStatusOrderByCreatedAtDesc(orgId, status);

        return list.stream().map(jr -> toResponse(jr, orgName)).toList();
    }

    /**
     * Duyệt yêu cầu gia nhập: kiểm tra hạn mức thành viên, tạo tài khoản ACTIVE và gán phòng ban/vai trò.
     */
    @Transactional
    public UserMemberResponse approveJoinRequest(
            UserPrincipal principal,
            UUID joinRequestId,
            ApproveJoinRequestBody body
    ) {
        UUID orgId = requireCompanyAdminOrgId(principal);
        if (body.role() == Role.SYSTEM_ADMIN) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "BAD_REQUEST",
                    "Không được phép gán vai trò SYSTEM_ADMIN cho nhân sự công ty."
            );
        }

        JoinRequestEntity jr = joinRequestRepository.findByIdAndOrgId(joinRequestId, orgId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "RESOURCE_NOT_FOUND",
                        "Không tìm thấy yêu cầu gia nhập trong công ty."
                ));

        if (jr.getStatus() != JoinRequestStatus.PENDING) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "RESOURCE_CONFLICT",
                    "Yêu cầu gia nhập này đã được xử lý trước đó."
            );
        }

        if (userRepository.existsByEmailIgnoreCase(jr.getEmail())) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "RESOURCE_ALREADY_EXISTS",
                    "Email đã tồn tại trong hệ thống."
            );
        }

        ensureMemberQuotaAvailable(orgId);

        Set<UUID> uniqueDeptIds = new LinkedHashSet<>(body.departmentIds());
        List<DepartmentEntity> foundDepts = departmentRepository.findByOrgIdAndIdInAndDeletedAtIsNull(orgId, uniqueDeptIds);
        if (foundDepts.size() != uniqueDeptIds.size()) {
            throw new ApiException(
                    HttpStatus.NOT_FOUND,
                    "RESOURCE_NOT_FOUND",
                    "Một hoặc nhiều phòng ban không tồn tại trong công ty."
            );
        }

        UserEntity user = new UserEntity();
        user.setOrgId(orgId);
        user.setEmail(jr.getEmail());
        user.setFullName(jr.getFullName());
        user.setPasswordHash(jr.getPasswordHash());
        user.setRole(body.role());
        user.setStatus(UserStatus.ACTIVE);
        user.setTokenVersion(1);
        user = userRepository.save(user);

        for (UUID deptId : uniqueDeptIds) {
            userRepository.addUserToDepartment(user.getId(), deptId);
        }

        jr.setStatus(JoinRequestStatus.APPROVED);
        jr.setReviewedBy(principal.userId());
        jr.setReviewedAt(Instant.now());
        joinRequestRepository.save(jr);

        auditEventService.record(
                orgId,
                principal.userId(),
                "APPROVE_JOIN_REQUEST",
                "USER",
                user.getId(),
                Map.of("joinRequestId", jr.getId().toString(), "role", user.getRole().name())
        );

        jdbcTemplate.update(
                """
                INSERT INTO notifications (id, org_id, recipient_id, type, title, target_id, is_read)
                VALUES (gen_random_uuid(), ?, ?, 'JOIN_APPROVED', 'Yêu cầu gia nhập công ty của bạn đã được phê duyệt', ?, FALSE)
                """,
                orgId,
                user.getId(),
                user.getId()
        );

        return new UserMemberResponse(
                user.getId(),
                user.getOrgId(),
                user.getEmail(),
                user.getFullName(),
                user.getRole(),
                user.getStatus(),
                List.copyOf(uniqueDeptIds),
                user.getCreatedAt(),
                0L
        );
    }

    /**
     * Từ chối yêu cầu gia nhập công ty (có thể kèm lý do từ chối).
     */
    @Transactional
    public JoinRequestResponse rejectJoinRequest(
            UserPrincipal principal,
            UUID joinRequestId,
            RejectJoinRequestBody body
    ) {
        UUID orgId = requireCompanyAdminOrgId(principal);
        JoinRequestEntity jr = joinRequestRepository.findByIdAndOrgId(joinRequestId, orgId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "RESOURCE_NOT_FOUND",
                        "Không tìm thấy yêu cầu gia nhập trong công ty."
                ));

        if (jr.getStatus() != JoinRequestStatus.PENDING) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "RESOURCE_CONFLICT",
                    "Yêu cầu gia nhập này đã được xử lý trước đó."
            );
        }

        String reason = (body != null && body.rejectReason() != null && !body.rejectReason().isBlank())
                ? body.rejectReason().trim()
                : null;

        jr.setStatus(JoinRequestStatus.REJECTED);
        jr.setRejectReason(reason);
        jr.setReviewedBy(principal.userId());
        jr.setReviewedAt(Instant.now());
        jr = joinRequestRepository.save(jr);

        auditEventService.record(
                orgId,
                principal.userId(),
                "REJECT_JOIN_REQUEST",
                "JOIN_REQUEST",
                jr.getId(),
                Map.of("status", jr.getStatus().name())
        );

        OrganizationEntity org = organizationRepository.findById(orgId).orElse(null);
        return toResponse(jr, org == null ? null : org.getName());
    }

    /**
     * Xóa một bản ghi lịch sử yêu cầu gia nhập đã xử lý (APPROVED hoặc REJECTED).
     */
    @Transactional
    public void deleteProcessedJoinRequest(UserPrincipal principal, UUID joinRequestId) {
        UUID orgId = requireCompanyAdminOrgId(principal);
        JoinRequestEntity jr = joinRequestRepository.findByIdAndOrgId(joinRequestId, orgId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "RESOURCE_NOT_FOUND",
                        "Không tìm thấy yêu cầu gia nhập trong công ty."
                ));
        if (jr.getStatus() == JoinRequestStatus.PENDING) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "RESOURCE_CONFLICT",
                    "Không thể xóa yêu cầu đang chờ duyệt. Vui lòng duyệt hoặc từ chối trước."
            );
        }
        joinRequestRepository.delete(jr);
        auditEventService.record(
                orgId,
                principal.userId(),
                "DELETE_JOIN_REQUEST",
                "JOIN_REQUEST",
                joinRequestId,
                Map.of("previousStatus", jr.getStatus().name())
        );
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

    private UUID requireCompanyAdminOrgId(UserPrincipal principal) {
        if (principal == null || principal.isSystemAdmin() || principal.orgId() == null) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "AUTH_FORBIDDEN",
                    "Tài khoản không thuộc công ty hợp lệ."
            );
        }
        return principal.orgId();
    }

    private JoinRequestResponse toResponse(JoinRequestEntity jr, String orgName) {
        return new JoinRequestResponse(
                jr.getId(),
                jr.getOrgId(),
                orgName,
                jr.getEmail(),
                jr.getFullName(),
                jr.getNote(),
                jr.getRejectReason(),
                jr.getStatus(),
                jr.getReviewedBy(),
                jr.getReviewedAt(),
                jr.getCreatedAt()
        );
    }
}
