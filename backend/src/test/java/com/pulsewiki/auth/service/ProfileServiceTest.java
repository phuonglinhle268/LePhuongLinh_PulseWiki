package com.pulsewiki.auth.service;

import com.pulsewiki.audit.service.AuditEventService;
import com.pulsewiki.auth.dto.request.UpdateProfileRequest;
import com.pulsewiki.auth.dto.response.ProfileResponse;
import com.pulsewiki.auth.dto.response.RevokeSessionsResponse;
import com.pulsewiki.auth.model.entity.DepartmentEntity;
import com.pulsewiki.auth.model.entity.OrganizationEntity;
import com.pulsewiki.auth.model.entity.UserEntity;
import com.pulsewiki.auth.model.enums.Role;
import com.pulsewiki.auth.model.enums.UserStatus;
import com.pulsewiki.auth.repository.DepartmentRepository;
import com.pulsewiki.auth.repository.OrganizationRepository;
import com.pulsewiki.auth.repository.UserRepository;
import com.pulsewiki.auth.security.UserPrincipal;
import com.pulsewiki.common.exception.ApiException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.file.Path;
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

/**
 * Unit test cho {@link ProfileService} (KAN-161).
 */
@ExtendWith(MockitoExtension.class)
class ProfileServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private OrganizationRepository organizationRepository;

    @Mock
    private DepartmentRepository departmentRepository;

    @Mock
    private AuditEventService auditEventService;

    private ProfileService profileService;

    @TempDir
    Path tempDir;

    @BeforeEach
    void setUp() {
        profileService = new ProfileService(
                userRepository,
                organizationRepository,
                departmentRepository,
                auditEventService,
                tempDir.toString()
        );
    }

    @Test
    void getProfile_returnsUserOrgAndDepartmentsFromDatabase() {
        UUID orgId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID deptId = UUID.randomUUID();

        UserEntity user = buildUser(userId, orgId, "editor@alpha.vn", "Nguyễn Văn A", Role.EDITOR, 2);
        OrganizationEntity org = new OrganizationEntity();
        org.setId(orgId);
        org.setName("Alpha Tech");
        org.setSlug("alpha-tech");

        DepartmentEntity dept = new DepartmentEntity();
        dept.setId(deptId);
        dept.setOrgId(orgId);
        dept.setName("Kỹ thuật");

        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(organizationRepository.findById(orgId)).thenReturn(Optional.of(org));
        when(userRepository.findDepartmentIdsByUserId(userId)).thenReturn(List.of(deptId));
        when(departmentRepository.findByOrgIdAndIdInAndDeletedAtIsNull(orgId, List.of(deptId)))
                .thenReturn(List.of(dept));

        UserPrincipal principal = new UserPrincipal(userId, orgId, "editor@alpha.vn", "Old Name", Role.EDITOR, 2, Set.of(deptId));
        ProfileResponse response = profileService.getProfile(principal);

        assertThat(response.id()).isEqualTo(userId);
        assertThat(response.orgId()).isEqualTo(orgId);
        assertThat(response.orgName()).isEqualTo("Alpha Tech");
        assertThat(response.orgSlug()).isEqualTo("alpha-tech");
        assertThat(response.fullName()).isEqualTo("Nguyễn Văn A");
        assertThat(response.role()).isEqualTo(Role.EDITOR);
        assertThat(response.tokenVersion()).isEqualTo(2);
        assertThat(response.departments()).hasSize(1);
        assertThat(response.departments().get(0).name()).isEqualTo("Kỹ thuật");
    }

    @Test
    void getProfile_systemAdminWithoutOrg_returnsNullOrgFields() {
        UUID userId = UUID.randomUUID();
        UserEntity sysAdmin = buildUser(userId, null, "sys@pulsewiki.vn", "Platform Admin", Role.SYSTEM_ADMIN, 1);

        when(userRepository.findById(userId)).thenReturn(Optional.of(sysAdmin));
        when(userRepository.findDepartmentIdsByUserId(userId)).thenReturn(List.of());

        UserPrincipal principal = new UserPrincipal(userId, null, "sys@pulsewiki.vn", "Platform Admin", Role.SYSTEM_ADMIN, 1, Set.of());
        ProfileResponse response = profileService.getProfile(principal);

        assertThat(response.orgId()).isNull();
        assertThat(response.orgName()).isNull();
        assertThat(response.orgSlug()).isNull();
        assertThat(response.role()).isEqualTo(Role.SYSTEM_ADMIN);
        assertThat(response.departments()).isEmpty();
    }

    @Test
    void updateProfile_normalizesFullNameDoesNotChangeRoleOrOrgAndWritesSafeAudit() {
        UUID orgId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UserEntity user = buildUser(userId, orgId, "viewer@alpha.vn", "Tên Cũ", Role.VIEWER, 1);

        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(userRepository.save(any(UserEntity.class))).thenAnswer(inv -> inv.getArgument(0));
        when(organizationRepository.findById(orgId)).thenReturn(Optional.empty());
        when(userRepository.findDepartmentIdsByUserId(userId)).thenReturn(List.of());

        UserPrincipal principal = new UserPrincipal(userId, orgId, "viewer@alpha.vn", "Tên Cũ", Role.VIEWER, 1, Set.of());
        ProfileResponse response = profileService.updateProfile(principal, new UpdateProfileRequest("  Trần   Thị   B  "));

        assertThat(response.fullName()).isEqualTo("Trần Thị B");
        assertThat(user.getRole()).isEqualTo(Role.VIEWER);
        assertThat(user.getOrgId()).isEqualTo(orgId);
        verify(auditEventService).record(
                eq(orgId),
                eq(userId),
                eq("UPDATE_PROFILE"),
                eq("USER"),
                eq(userId),
                eq(Map.of("updatedFields", List.of("fullName")))
        );
    }

    @Test
    void updateProfile_blankAfterTrim_throwsBadRequest() {
        UUID orgId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UserEntity user = buildUser(userId, orgId, "viewer@alpha.vn", "Tên Cũ", Role.VIEWER, 1);
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));

        UserPrincipal principal = new UserPrincipal(userId, orgId, "viewer@alpha.vn", "Tên Cũ", Role.VIEWER, 1, Set.of());

        assertThatThrownBy(() -> profileService.updateProfile(principal, new UpdateProfileRequest("   ")))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("Họ và tên");
    }

    @Test
    void revokeAllSessions_incrementsTokenVersionAndRecordsAudit() {
        UUID orgId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UserEntity user = buildUser(userId, orgId, "owner@alpha.vn", "Doc Owner", Role.DOC_OWNER, 3);

        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(userRepository.save(any(UserEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        UserPrincipal principal = new UserPrincipal(userId, orgId, "owner@alpha.vn", "Doc Owner", Role.DOC_OWNER, 3, Set.of());
        RevokeSessionsResponse response = profileService.revokeAllSessions(principal);

        assertThat(response.tokenVersion()).isEqualTo(4);
        assertThat(user.getTokenVersion()).isEqualTo(4);
        verify(auditEventService).record(
                eq(orgId),
                eq(userId),
                eq("REVOKE_SESSIONS"),
                eq("USER"),
                eq(userId),
                eq(Map.of("tokenVersion", 4))
        );
    }

    @Test
    void updateProfile_withValidHttpsAvatarUrl_savesAvatarUrl() {
        UUID orgId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UserEntity user = buildUser(userId, orgId, "viewer@alpha.vn", "Alpha Viewer", Role.VIEWER, 1);

        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(userRepository.save(any(UserEntity.class))).thenAnswer(inv -> inv.getArgument(0));
        when(organizationRepository.findById(orgId)).thenReturn(Optional.empty());
        when(userRepository.findDepartmentIdsByUserId(userId)).thenReturn(List.of());

        UserPrincipal principal = new UserPrincipal(userId, orgId, "viewer@alpha.vn", "Alpha Viewer", Role.VIEWER, 1, Set.of());
        ProfileResponse response = profileService.updateProfile(
                principal,
                new UpdateProfileRequest("Alpha Viewer", "https://cdn.example.com/avatar.png")
        );

        assertThat(response.avatarUrl()).isEqualTo("https://cdn.example.com/avatar.png");
    }

    @Test
    void updateProfile_withJavascriptAvatarUrl_throwsBadRequest() {
        UUID orgId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UserEntity user = buildUser(userId, orgId, "viewer@alpha.vn", "Alpha Viewer", Role.VIEWER, 1);
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));

        UserPrincipal principal = new UserPrincipal(userId, orgId, "viewer@alpha.vn", "Alpha Viewer", Role.VIEWER, 1, Set.of());

        assertThatThrownBy(() -> profileService.updateProfile(
                principal,
                new UpdateProfileRequest("Alpha Viewer", "javascript:alert(1)")
        )).isInstanceOf(ApiException.class)
                .hasMessageContaining("http://");
    }

    @Test
    void uploadAvatar_validPngMagicBytes_storesFileAndReturnsAvatarUrl() {
        UUID orgId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UserEntity user = buildUser(userId, orgId, "viewer@alpha.vn", "Alpha Viewer", Role.VIEWER, 1);

        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(userRepository.save(any(UserEntity.class))).thenAnswer(inv -> inv.getArgument(0));
        when(organizationRepository.findById(orgId)).thenReturn(Optional.empty());
        when(userRepository.findDepartmentIdsByUserId(userId)).thenReturn(List.of());

        byte[] pngBytes = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00, 0x00, 0x00, 0x0D};
        MockMultipartFile file = new MockMultipartFile("file", "avatar.png", "image/png", pngBytes);

        UserPrincipal principal = new UserPrincipal(userId, orgId, "viewer@alpha.vn", "Alpha Viewer", Role.VIEWER, 1, Set.of());
        ProfileResponse response = profileService.uploadAvatar(principal, file);

        assertThat(response.avatarUrl()).startsWith("/api/v1/profile/avatar/" + userId + "/").endsWith(".png");
    }

    @Test
    void uploadAvatar_invalidMagicBytes_throwsBadRequest() {
        UUID orgId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UserEntity user = buildUser(userId, orgId, "viewer@alpha.vn", "Alpha Viewer", Role.VIEWER, 1);
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));

        MockMultipartFile fakePng = new MockMultipartFile("file", "evil.png", "image/png", "not-an-image-at-all".getBytes());
        UserPrincipal principal = new UserPrincipal(userId, orgId, "viewer@alpha.vn", "Alpha Viewer", Role.VIEWER, 1, Set.of());

        assertThatThrownBy(() -> profileService.uploadAvatar(principal, fakePng))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("PNG, JPEG hoặc WEBP");
    }

    private UserEntity buildUser(UUID id, UUID orgId, String email, String fullName, Role role, int tokenVersion) {
        UserEntity user = new UserEntity();
        user.setId(id);
        user.setOrgId(orgId);
        user.setEmail(email);
        user.setFullName(fullName);
        user.setRole(role);
        user.setStatus(UserStatus.ACTIVE);
        user.setTokenVersion(tokenVersion);
        return user;
    }
}
