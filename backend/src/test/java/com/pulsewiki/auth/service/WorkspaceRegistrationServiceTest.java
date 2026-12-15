package com.pulsewiki.auth.service;

import com.pulsewiki.audit.service.AuditEventService;
import com.pulsewiki.auth.dto.request.RegisterWorkspaceRequest;
import com.pulsewiki.auth.dto.response.RegisterWorkspaceResponse;
import com.pulsewiki.auth.model.entity.DepartmentEntity;
import com.pulsewiki.auth.model.entity.OrganizationEntity;
import com.pulsewiki.auth.model.entity.UserEntity;
import com.pulsewiki.auth.model.enums.Role;
import com.pulsewiki.auth.model.enums.UserStatus;
import com.pulsewiki.auth.model.enums.WorkspaceType;
import com.pulsewiki.auth.repository.DepartmentRepository;
import com.pulsewiki.auth.repository.OrganizationRepository;
import com.pulsewiki.auth.repository.UserRepository;
import com.pulsewiki.auth.security.JwtProperties;
import com.pulsewiki.auth.security.JwtService;
import com.pulsewiki.billing.service.SubscriptionProvisioningService;
import com.pulsewiki.common.exception.ApiException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WorkspaceRegistrationServiceTest {

    private static final String TEST_SECRET = "test-jwt-secret-key-at-least-32-bytes-long-for-hs256-signing";

    @Mock
    private OrganizationRepository organizationRepository;

    @Mock
    private DepartmentRepository departmentRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private SubscriptionProvisioningService subscriptionProvisioningService;

    @Mock
    private AuditEventService auditEventService;

    private PasswordEncoder passwordEncoder;
    private JwtService jwtService;
    private WorkspaceRegistrationService registrationService;

    @BeforeEach
    void setUp() {
        passwordEncoder = new BCryptPasswordEncoder(4);
        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-15T03:00:00Z"), ZoneOffset.UTC);
        jwtService = new JwtService(new JwtProperties(TEST_SECRET, 1_800_000L, 604_800_000L), fixedClock);
        registrationService = new WorkspaceRegistrationService(
                organizationRepository,
                departmentRepository,
                userRepository,
                subscriptionProvisioningService,
                passwordEncoder,
                jwtService,
                auditEventService
        );
    }

    @Test
    void registerWorkspace_shouldCreateOrgDefaultDeptFreePlanAdminUserAndReturnTokens() {
        UUID orgId = UUID.randomUUID();
        UUID deptId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();

        when(userRepository.existsByEmailIgnoreCase("founder@anhduong.vn")).thenReturn(false);
        when(organizationRepository.existsBySlug("cong-ty-anh-duong")).thenReturn(false);
        when(organizationRepository.existsByJoinCode(any())).thenReturn(false);
        when(organizationRepository.save(any(OrganizationEntity.class))).thenAnswer(inv -> {
            OrganizationEntity org = inv.getArgument(0);
            org.setId(orgId);
            return org;
        });
        when(departmentRepository.save(any(DepartmentEntity.class))).thenAnswer(inv -> {
            DepartmentEntity dept = inv.getArgument(0);
            dept.setId(deptId);
            return dept;
        });
        when(subscriptionProvisioningService.provisionFreePlan(orgId)).thenReturn("FREE");
        when(userRepository.save(any(UserEntity.class))).thenAnswer(inv -> {
            UserEntity u = inv.getArgument(0);
            u.setId(userId);
            return u;
        });

        RegisterWorkspaceRequest req = new RegisterWorkspaceRequest(
                "Trần Minh Đức",
                "  FOUNDER@AnhDuong.vn ",
                "StrongPass@2026",
                "Công ty Ánh Dương",
                null,
                WorkspaceType.ORGANIZATION
        );

        RegisterWorkspaceResponse res = registrationService.registerWorkspace(req);

        assertThat(res.accessToken()).isNotBlank();
        assertThat(res.refreshToken()).isNotBlank();
        assertThat(res.tokenType()).isEqualTo("Bearer");
        assertThat(res.expiresIn()).isEqualTo(1800L);

        assertThat(res.user().id()).isEqualTo(userId);
        assertThat(res.user().orgId()).isEqualTo(orgId);
        assertThat(res.user().email()).isEqualTo("founder@anhduong.vn");
        assertThat(res.user().role()).isEqualTo(Role.COMPANY_ADMIN);
        assertThat(res.user().departmentIds()).containsExactly(deptId);

        assertThat(res.workspace().id()).isEqualTo(orgId);
        assertThat(res.workspace().name()).isEqualTo("Công ty Ánh Dương");
        assertThat(res.workspace().slug()).isEqualTo("cong-ty-anh-duong");
        assertThat(res.workspace().workspaceType()).isEqualTo(WorkspaceType.ORGANIZATION);
        assertThat(res.workspace().joinCode()).startsWith("PW-");
        assertThat(res.workspace().planCode()).isEqualTo("FREE");
        assertThat(res.workspace().defaultDepartmentId()).isEqualTo(deptId);
        assertThat(res.workspace().defaultDepartmentName()).isEqualTo("Chung");

        ArgumentCaptor<DepartmentEntity> deptCaptor = ArgumentCaptor.forClass(DepartmentEntity.class);
        verify(departmentRepository).save(deptCaptor.capture());
        assertThat(deptCaptor.getValue().getOrgId()).isEqualTo(orgId);
        assertThat(deptCaptor.getValue().getName()).isEqualTo("Chung");

        ArgumentCaptor<UserEntity> userCaptor = ArgumentCaptor.forClass(UserEntity.class);
        verify(userRepository).save(userCaptor.capture());
        assertThat(userCaptor.getValue().getRole()).isEqualTo(Role.COMPANY_ADMIN);
        assertThat(userCaptor.getValue().getStatus()).isEqualTo(UserStatus.ACTIVE);
        assertThat(passwordEncoder.matches("StrongPass@2026", userCaptor.getValue().getPasswordHash())).isTrue();

        verify(userRepository).addUserToDepartment(userId, deptId);
        verify(subscriptionProvisioningService).provisionFreePlan(orgId);
        verify(auditEventService).record(eq(orgId), eq(userId), eq("REGISTER_WORKSPACE"), eq("ORGANIZATION"), eq(orgId), any());
    }

    @Test
    void registerWorkspace_shouldSupportPersonalWorkspaceWithDefaultCompanyAdminRole() {
        UUID orgId = UUID.randomUUID();
        UUID deptId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();

        when(userRepository.existsByEmailIgnoreCase("solo@gmail.com")).thenReturn(false);
        when(organizationRepository.existsBySlug("khong-gian-ca-nhan")).thenReturn(false);
        when(organizationRepository.existsByJoinCode(any())).thenReturn(false);
        when(organizationRepository.save(any(OrganizationEntity.class))).thenAnswer(inv -> {
            OrganizationEntity org = inv.getArgument(0);
            org.setId(orgId);
            return org;
        });
        when(departmentRepository.save(any(DepartmentEntity.class))).thenAnswer(inv -> {
            DepartmentEntity dept = inv.getArgument(0);
            dept.setId(deptId);
            return dept;
        });
        when(subscriptionProvisioningService.provisionFreePlan(orgId)).thenReturn("FREE");
        when(userRepository.save(any(UserEntity.class))).thenAnswer(inv -> {
            UserEntity u = inv.getArgument(0);
            u.setId(userId);
            return u;
        });

        RegisterWorkspaceResponse res = registrationService.registerWorkspace(new RegisterWorkspaceRequest(
                "Nguyễn Văn An",
                "solo@gmail.com",
                "PersonalPass@2026",
                "Không gian Cá nhân",
                "khong-gian-ca-nhan",
                WorkspaceType.PERSONAL
        ));

        assertThat(res.workspace().workspaceType()).isEqualTo(WorkspaceType.PERSONAL);
        assertThat(res.user().role()).isEqualTo(Role.COMPANY_ADMIN);
    }

    @Test
    void registerWorkspace_shouldReject409_whenEmailAlreadyExists() {
        when(userRepository.existsByEmailIgnoreCase("admin@alpha.vn")).thenReturn(true);

        assertThatThrownBy(() -> registrationService.registerWorkspace(new RegisterWorkspaceRequest(
                "Duplicate User",
                "admin@alpha.vn",
                "StrongPass@2026",
                "New Corp",
                "new-corp",
                WorkspaceType.ORGANIZATION
        )))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException apiEx = (ApiException) ex;
                    assertThat(apiEx.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(apiEx.getErrorCode()).isEqualTo("RESOURCE_ALREADY_EXISTS");
                });

        verifyNoInteractions(organizationRepository, departmentRepository, subscriptionProvisioningService);
    }

    @Test
    void registerWorkspace_shouldReject409_whenExplicitWorkspaceSlugAlreadyExists() {
        when(userRepository.existsByEmailIgnoreCase("new@gamma.vn")).thenReturn(false);
        when(organizationRepository.existsBySlug("alpha-tech")).thenReturn(true);

        assertThatThrownBy(() -> registrationService.registerWorkspace(new RegisterWorkspaceRequest(
                "New Admin",
                "new@gamma.vn",
                "StrongPass@2026",
                "Alpha Clone",
                "alpha-tech",
                WorkspaceType.ORGANIZATION
        )))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException apiEx = (ApiException) ex;
                    assertThat(apiEx.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(apiEx.getErrorCode()).isEqualTo("RESOURCE_ALREADY_EXISTS");
                });

        verifyNoInteractions(departmentRepository, subscriptionProvisioningService);
    }

    @Test
    void registerWorkspace_shouldAppendSuffix_whenAutoGeneratedSlugCollides() {
        UUID orgId = UUID.randomUUID();
        UUID deptId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();

        when(userRepository.existsByEmailIgnoreCase("owner@gamma.vn")).thenReturn(false);
        when(organizationRepository.existsBySlug("alpha-tech")).thenReturn(true);
        when(organizationRepository.existsBySlug(org.mockito.ArgumentMatchers.argThat(s -> s != null && s.startsWith("alpha-tech-"))))
                .thenReturn(false);
        when(organizationRepository.existsByJoinCode(any())).thenReturn(false);
        when(organizationRepository.save(any(OrganizationEntity.class))).thenAnswer(inv -> {
            OrganizationEntity org = inv.getArgument(0);
            org.setId(orgId);
            return org;
        });
        when(departmentRepository.save(any(DepartmentEntity.class))).thenAnswer(inv -> {
            DepartmentEntity dept = inv.getArgument(0);
            dept.setId(deptId);
            return dept;
        });
        when(subscriptionProvisioningService.provisionFreePlan(orgId)).thenReturn("FREE");
        when(userRepository.save(any(UserEntity.class))).thenAnswer(inv -> {
            UserEntity u = inv.getArgument(0);
            u.setId(userId);
            return u;
        });

        RegisterWorkspaceResponse res = registrationService.registerWorkspace(new RegisterWorkspaceRequest(
                "Gamma Founder",
                "owner@gamma.vn",
                "StrongPass@2026",
                "Alpha Tech",
                null,
                null
        ));

        assertThat(res.workspace().slug()).startsWith("alpha-tech-");
        assertThat(res.workspace().workspaceType()).isEqualTo(WorkspaceType.ORGANIZATION);
    }
}
