package com.pulsewiki.auth.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pulsewiki.audit.service.AuditEventService;
import com.pulsewiki.auth.dto.request.CreateDepartmentRequest;
import com.pulsewiki.auth.dto.request.CreateUserRequest;
import com.pulsewiki.auth.dto.request.UpdateOrgSettingsRequest;
import com.pulsewiki.auth.dto.request.UpdateUserRequest;
import com.pulsewiki.auth.dto.response.DepartmentResponse;
import com.pulsewiki.auth.dto.response.OrgSettingsResponse;
import com.pulsewiki.auth.dto.response.UserMemberResponse;
import com.pulsewiki.auth.model.entity.DepartmentEntity;
import com.pulsewiki.auth.model.entity.OrganizationEntity;
import com.pulsewiki.auth.model.entity.UserEntity;
import com.pulsewiki.auth.model.enums.PiiPolicy;
import com.pulsewiki.auth.model.enums.Role;
import com.pulsewiki.auth.model.enums.UserStatus;
import com.pulsewiki.auth.repository.DepartmentRepository;
import com.pulsewiki.auth.repository.OrganizationRepository;
import com.pulsewiki.auth.repository.UserRepository;
import com.pulsewiki.auth.security.UserPrincipal;
import com.pulsewiki.billing.dto.response.OrgQuotaLimits;
import com.pulsewiki.billing.service.OrgQuotaService;
import com.pulsewiki.common.exception.ApiException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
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
class OrgAdminServicesTest {

    @Mock
    private DepartmentRepository departmentRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private OrganizationRepository organizationRepository;

    @Mock
    private OrgQuotaService orgQuotaService;

    @Mock
    private AuditEventService auditEventService;

    private DepartmentService departmentService;
    private UserManagementService userManagementService;
    private OrgSettingsService orgSettingsService;

    private UUID orgId;
    private UUID adminId;
    private UUID deptId;
    private UserPrincipal adminPrincipal;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(Instant.parse("2026-12-15T13:30:00Z"), ZoneOffset.UTC);
        departmentService = new DepartmentService(departmentRepository, orgQuotaService, auditEventService, clock);
        userManagementService = new UserManagementService(
                userRepository,
                departmentRepository,
                orgQuotaService,
                new BCryptPasswordEncoder(4),
                auditEventService
        );
        orgSettingsService = new OrgSettingsService(organizationRepository, new ObjectMapper(), auditEventService);

        orgId = UUID.fromString("22222222-2222-2222-2222-222222222201");
        adminId = UUID.fromString("55555555-5555-5555-5555-555555555501");
        deptId = UUID.fromString("44444444-4444-4444-4444-444444444401");
        adminPrincipal = new UserPrincipal(
                adminId, orgId, "admin@alpha.vn", "Nguyễn Minh Quân",
                Role.COMPANY_ADMIN, 1, Set.of(deptId)
        );
    }

    @Test
    void createDepartment_shouldReject429_whenDepartmentQuotaExceeded() {
        when(orgQuotaService.getQuotaLimits(orgId))
                .thenReturn(new OrgQuotaLimits("FREE", 5, 2, 50, 10, 50));
        when(departmentRepository.countByOrgIdAndDeletedAtIsNull(orgId)).thenReturn(2L);

        assertThatThrownBy(() -> departmentService.create(
                adminPrincipal,
                new CreateDepartmentRequest("Pháp chế", "Hợp đồng & tuân thủ")
        ))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException apiEx = (ApiException) ex;
                    assertThat(apiEx.getStatus()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
                    assertThat(apiEx.getErrorCode()).isEqualTo("QUOTA_EXCEEDED");
                });
    }

    @Test
    void deleteDepartment_shouldReject409_whenActiveDocumentsExist() {
        DepartmentEntity dept = new DepartmentEntity();
        dept.setId(deptId);
        dept.setOrgId(orgId);
        dept.setName("Nhân sự");

        when(departmentRepository.findByIdAndOrgIdAndDeletedAtIsNull(deptId, orgId)).thenReturn(Optional.of(dept));
        when(departmentRepository.countActiveDocuments(orgId, deptId)).thenReturn(3L);

        assertThatThrownBy(() -> departmentService.softDelete(adminPrincipal, deptId))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException apiEx = (ApiException) ex;
                    assertThat(apiEx.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(apiEx.getErrorCode()).isEqualTo("DEPARTMENT_HAS_ACTIVE_DOCS");
                });
    }

    @Test
    void deleteDepartment_shouldSoftDeleteAndRecordAudit_whenNoActiveDocuments() {
        DepartmentEntity dept = new DepartmentEntity();
        dept.setId(deptId);
        dept.setOrgId(orgId);
        dept.setName("Truyền thông");

        when(departmentRepository.findByIdAndOrgIdAndDeletedAtIsNull(deptId, orgId)).thenReturn(Optional.of(dept));
        when(departmentRepository.countActiveDocuments(orgId, deptId)).thenReturn(0L);
        when(departmentRepository.save(any(DepartmentEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        departmentService.softDelete(adminPrincipal, deptId);

        assertThat(dept.getDeletedAt()).isEqualTo(Instant.parse("2026-12-15T13:30:00Z"));
        verify(auditEventService).record(eq(orgId), eq(adminId), eq("DELETE_DEPARTMENT"), eq("DEPARTMENT"), eq(deptId), any());
    }

    @Test
    void createDepartment_shouldReturnCreatedDepartment_whenValid() {
        UUID newDeptId = UUID.randomUUID();
        when(orgQuotaService.getQuotaLimits(orgId))
                .thenReturn(new OrgQuotaLimits("PRO", 30, 999, 2000, 500, 1500));
        when(departmentRepository.countByOrgIdAndDeletedAtIsNull(orgId)).thenReturn(3L);
        when(departmentRepository.existsByOrgIdAndNameIgnoreCase(orgId, "Pháp chế")).thenReturn(false);
        when(departmentRepository.save(any(DepartmentEntity.class))).thenAnswer(inv -> {
            DepartmentEntity saved = inv.getArgument(0);
            saved.setId(newDeptId);
            return saved;
        });

        DepartmentResponse res = departmentService.create(
                adminPrincipal,
                new CreateDepartmentRequest("  Pháp chế ", "Quản lý hợp đồng")
        );

        assertThat(res.id()).isEqualTo(newDeptId);
        assertThat(res.name()).isEqualTo("Pháp chế");
        verify(auditEventService).record(eq(orgId), eq(adminId), eq("CREATE_DEPARTMENT"), eq("DEPARTMENT"), eq(newDeptId), any());
    }

    @Test
    void createUser_shouldRejectSystemAdminRoleAssignment() {
        assertThatThrownBy(() -> userManagementService.createUser(
                adminPrincipal,
                new CreateUserRequest(
                        "Trần Văn B",
                        "b@alpha.vn",
                        "StrongPass@2026",
                        Role.SYSTEM_ADMIN,
                        List.of(deptId)
                )
        ))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException apiEx = (ApiException) ex;
                    assertThat(apiEx.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(apiEx.getErrorCode()).isEqualTo("BAD_REQUEST");
                });
    }

    @Test
    void updateUser_shouldIncrementTokenVersion_whenRoleChanges() {
        UUID targetId = UUID.randomUUID();
        UserEntity target = new UserEntity();
        target.setId(targetId);
        target.setOrgId(orgId);
        target.setEmail("editor@alpha.vn");
        target.setFullName("Phạm Quốc Bảo");
        target.setRole(Role.EDITOR);
        target.setStatus(UserStatus.ACTIVE);
        target.setTokenVersion(1);

        when(userRepository.findByIdAndOrgId(targetId, orgId)).thenReturn(Optional.of(target));
        when(userRepository.save(any(UserEntity.class))).thenAnswer(inv -> inv.getArgument(0));
        when(userRepository.findDepartmentIdsByUserId(targetId)).thenReturn(List.of(deptId));

        UserMemberResponse res = userManagementService.updateUser(
                adminPrincipal,
                targetId,
                new UpdateUserRequest(Role.DOC_OWNER, null, null, null)
        );

        assertThat(res.role()).isEqualTo(Role.DOC_OWNER);
        assertThat(target.getTokenVersion()).isEqualTo(2);
        verify(auditEventService).record(eq(orgId), eq(adminId), eq("UPDATE_USER_ACCESS"), eq("USER"), eq(targetId), any());
    }

    @Test
    void updateUser_shouldBlockDeactivatingLastActiveCompanyAdmin() {
        UserEntity onlyAdmin = new UserEntity();
        onlyAdmin.setId(adminId);
        onlyAdmin.setOrgId(orgId);
        onlyAdmin.setEmail("admin@alpha.vn");
        onlyAdmin.setFullName("Nguyễn Minh Quân");
        onlyAdmin.setRole(Role.COMPANY_ADMIN);
        onlyAdmin.setStatus(UserStatus.ACTIVE);
        onlyAdmin.setTokenVersion(1);

        when(userRepository.findByIdAndOrgId(adminId, orgId)).thenReturn(Optional.of(onlyAdmin));
        when(userRepository.countByOrgIdAndRoleAndStatus(orgId, Role.COMPANY_ADMIN, UserStatus.ACTIVE)).thenReturn(1L);

        assertThatThrownBy(() -> userManagementService.updateUser(
                adminPrincipal,
                adminId,
                new UpdateUserRequest(Role.VIEWER, null, null, null)
        ))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException apiEx = (ApiException) ex;
                    assertThat(apiEx.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(apiEx.getErrorCode()).isEqualTo("BAD_REQUEST");
                });
    }

    @Test
    void updateOrgSettings_shouldPersistPolicyAndRecordAudit() {
        OrganizationEntity org = new OrganizationEntity();
        org.setId(orgId);
        org.setName("Alpha Tech");
        org.setSlug("alpha-tech");
        org.setSettingsJsonb("{\"review_cycle_days\": 90, \"pii_policy\": \"MASK_BEFORE_AI\", \"rag_min_rerank_score\": 0.45}");

        when(organizationRepository.findById(orgId)).thenReturn(Optional.of(org));
        when(organizationRepository.save(any(OrganizationEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        OrgSettingsResponse res = orgSettingsService.updateSettings(
                adminPrincipal,
                new UpdateOrgSettingsRequest(60, PiiPolicy.BLOCK, 0.55, "alpha.vn")
        );

        assertThat(res.reviewCycleDays()).isEqualTo(60);
        assertThat(res.piiPolicy()).isEqualTo(PiiPolicy.BLOCK);
        assertThat(res.ragMinRerankScore()).isEqualTo(0.55);
        assertThat(res.allowedEmailDomain()).isEqualTo("alpha.vn");
        verify(auditEventService).record(eq(orgId), eq(adminId), eq("UPDATE_ORG_SETTINGS"), eq("ORGANIZATION"), eq(orgId), any());
    }
}
