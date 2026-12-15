package com.pulsewiki.auth.service;

import com.pulsewiki.audit.service.AuditEventService;
import com.pulsewiki.auth.dto.request.RegisterWorkspaceRequest;
import com.pulsewiki.auth.dto.response.RegisterWorkspaceResponse;
import com.pulsewiki.auth.dto.response.UserProfileResponse;
import com.pulsewiki.auth.dto.response.WorkspaceSummaryResponse;
import com.pulsewiki.auth.model.entity.DepartmentEntity;
import com.pulsewiki.auth.model.entity.OrganizationEntity;
import com.pulsewiki.auth.model.entity.UserEntity;
import com.pulsewiki.auth.model.enums.OrganizationStatus;
import com.pulsewiki.auth.model.enums.Role;
import com.pulsewiki.auth.model.enums.UserStatus;
import com.pulsewiki.auth.model.enums.WorkspaceType;
import com.pulsewiki.auth.repository.DepartmentRepository;
import com.pulsewiki.auth.repository.OrganizationRepository;
import com.pulsewiki.auth.repository.UserRepository;
import com.pulsewiki.auth.security.JwtService;
import com.pulsewiki.billing.service.SubscriptionProvisioningService;
import com.pulsewiki.common.exception.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

@Service
public class WorkspaceRegistrationService {

    public static final String DEFAULT_DEPARTMENT_NAME = "Chung";
    private static final String DEFAULT_DEPARTMENT_DESCRIPTION = "Phòng ban mặc định của không gian làm việc";
    private static final String JOIN_CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final String SLUG_SUFFIX_ALPHABET = "abcdefghjkmnpqrstuvwxyz23456789";
    private static final Pattern COMBINING_MARKS = Pattern.compile("\\p{InCombiningDiacriticalMarks}+");
    private static final Pattern NON_ALNUM = Pattern.compile("[^a-z0-9]+");

    private final SecureRandom secureRandom = new SecureRandom();

    private final OrganizationRepository organizationRepository;
    private final DepartmentRepository departmentRepository;
    private final UserRepository userRepository;
    private final SubscriptionProvisioningService subscriptionProvisioningService;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final AuditEventService auditEventService;

    public WorkspaceRegistrationService(
            OrganizationRepository organizationRepository,
            DepartmentRepository departmentRepository,
            UserRepository userRepository,
            SubscriptionProvisioningService subscriptionProvisioningService,
            PasswordEncoder passwordEncoder,
            JwtService jwtService,
            AuditEventService auditEventService
    ) {
        this.organizationRepository = organizationRepository;
        this.departmentRepository = departmentRepository;
        this.userRepository = userRepository;
        this.subscriptionProvisioningService = subscriptionProvisioningService;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.auditEventService = auditEventService;
    }

    @Transactional
    public RegisterWorkspaceResponse registerWorkspace(RegisterWorkspaceRequest request) {
        String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);
        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "RESOURCE_ALREADY_EXISTS",
                    "Email đã được sử dụng trong hệ thống."
            );
        }

        String workspaceName = request.workspaceName().trim();
        WorkspaceType workspaceType = request.workspaceType() == null
                ? WorkspaceType.ORGANIZATION
                : request.workspaceType();
        String slug = resolveUniqueSlug(request.workspaceSlug(), workspaceName);
        String joinCode = generateUniqueJoinCode();

        OrganizationEntity org = new OrganizationEntity();
        org.setName(workspaceName);
        org.setSlug(slug);
        org.setWorkspaceType(workspaceType);
        org.setJoinCode(joinCode);
        org.setStatus(OrganizationStatus.ACTIVE);
        org = organizationRepository.save(org);

        DepartmentEntity defaultDept = new DepartmentEntity();
        defaultDept.setOrgId(org.getId());
        defaultDept.setName(DEFAULT_DEPARTMENT_NAME);
        defaultDept.setDescription(DEFAULT_DEPARTMENT_DESCRIPTION);
        defaultDept = departmentRepository.save(defaultDept);

        String planCode = subscriptionProvisioningService.provisionFreePlan(org.getId());

        UserEntity adminUser = new UserEntity();
        adminUser.setOrgId(org.getId());
        adminUser.setEmail(normalizedEmail);
        adminUser.setFullName(request.fullName().trim().replaceAll("\\s+", " "));
        adminUser.setPasswordHash(passwordEncoder.encode(request.password()));
        adminUser.setRole(Role.COMPANY_ADMIN);
        adminUser.setStatus(UserStatus.ACTIVE);
        adminUser.setTokenVersion(1);
        adminUser = userRepository.save(adminUser);

        userRepository.addUserToDepartment(adminUser.getId(), defaultDept.getId());

        auditEventService.record(
                org.getId(),
                adminUser.getId(),
                "REGISTER_WORKSPACE",
                "ORGANIZATION",
                org.getId(),
                Map.of("workspaceType", workspaceType.name(), "planCode", planCode)
        );

        String accessToken = jwtService.generateAccessToken(
                adminUser.getId(),
                org.getId(),
                adminUser.getEmail(),
                adminUser.getRole(),
                adminUser.getTokenVersion()
        );
        String refreshToken = jwtService.generateRefreshToken(
                adminUser.getId(),
                org.getId(),
                adminUser.getEmail(),
                adminUser.getRole(),
                adminUser.getTokenVersion()
        );

        UserProfileResponse userProfile = new UserProfileResponse(
                adminUser.getId(),
                org.getId(),
                adminUser.getEmail(),
                adminUser.getFullName(),
                adminUser.getRole(),
                List.of(defaultDept.getId())
        );

        WorkspaceSummaryResponse workspaceSummary = new WorkspaceSummaryResponse(
                org.getId(),
                org.getName(),
                org.getSlug(),
                org.getWorkspaceType(),
                org.getJoinCode(),
                planCode,
                defaultDept.getId(),
                defaultDept.getName()
        );

        return new RegisterWorkspaceResponse(
                accessToken,
                refreshToken,
                "Bearer",
                jwtService.getAccessExpirationSeconds(),
                userProfile,
                workspaceSummary
        );
    }

    private String resolveUniqueSlug(String explicitSlug, String workspaceName) {
        if (explicitSlug != null && !explicitSlug.isBlank()) {
            String normalized = explicitSlug.trim().toLowerCase(Locale.ROOT);
            if (organizationRepository.existsBySlug(normalized)) {
                throw new ApiException(
                        HttpStatus.CONFLICT,
                        "RESOURCE_ALREADY_EXISTS",
                        "Slug không gian làm việc đã tồn tại."
                );
            }
            return normalized;
        }

        String baseSlug = toSlug(workspaceName);
        if (!organizationRepository.existsBySlug(baseSlug)) {
            return baseSlug;
        }
        for (int attempt = 0; attempt < 10; attempt++) {
            String candidate = baseSlug + "-" + randomString(SLUG_SUFFIX_ALPHABET, 4);
            if (!organizationRepository.existsBySlug(candidate)) {
                return candidate;
            }
        }
        throw new ApiException(
                HttpStatus.CONFLICT,
                "RESOURCE_ALREADY_EXISTS",
                "Không thể tạo slug duy nhất. Vui lòng nhập slug tùy chỉnh."
        );
    }

    private String generateUniqueJoinCode() {
        for (int attempt = 0; attempt < 10; attempt++) {
            String candidate = "PW-" + randomString(JOIN_CODE_ALPHABET, 8);
            if (!organizationRepository.existsByJoinCode(candidate)) {
                return candidate;
            }
        }
        throw new ApiException(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "INTERNAL_SERVER_ERROR",
                "Không thể sinh mã mời tổ chức duy nhất. Vui lòng thử lại."
        );
    }

    private String toSlug(String input) {
        String replaced = input.replace('đ', 'd').replace('Đ', 'D');
        String normalized = Normalizer.normalize(replaced, Normalizer.Form.NFD);
        String ascii = COMBINING_MARKS.matcher(normalized).replaceAll("");
        String slug = NON_ALNUM.matcher(ascii.toLowerCase(Locale.ROOT)).replaceAll("-");
        slug = slug.replaceAll("^-+|-+$", "");
        if (slug.length() > 80) {
            slug = slug.substring(0, 80).replaceAll("-+$", "");
        }
        if (slug.length() < 3) {
            slug = "workspace-" + randomString(SLUG_SUFFIX_ALPHABET, 4);
        }
        return slug;
    }

    private String randomString(String alphabet, int length) {
        StringBuilder sb = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            sb.append(alphabet.charAt(secureRandom.nextInt(alphabet.length())));
        }
        return sb.toString();
    }
}
