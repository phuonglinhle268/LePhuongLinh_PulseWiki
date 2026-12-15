package com.pulsewiki.auth.security;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pulsewiki.auth.model.entity.OrganizationEntity;
import com.pulsewiki.auth.model.entity.UserEntity;
import com.pulsewiki.auth.model.enums.OrganizationStatus;
import com.pulsewiki.auth.model.enums.Role;
import com.pulsewiki.auth.model.enums.UserStatus;
import com.pulsewiki.auth.repository.OrganizationRepository;
import com.pulsewiki.auth.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class JwtAuthFilterTest {

    private static final String TEST_SECRET = "test-jwt-secret-key-at-least-32-bytes-long-for-hs256-signing";

    @Mock
    private UserRepository userRepository;

    @Mock
    private OrganizationRepository organizationRepository;

    private JwtService jwtService;
    private ObjectMapper objectMapper;
    private JwtAuthFilter filter;

    private UUID userId;
    private UUID orgId;
    private UUID deptId;

    @BeforeEach
    void setUp() {
        SecurityContextHolder.clearContext();
        JwtProperties properties = new JwtProperties(TEST_SECRET, 1_800_000L, 604_800_000L);
        jwtService = new JwtService(properties, Clock.systemUTC());
        objectMapper = new ObjectMapper();
        filter = new JwtAuthFilter(jwtService, userRepository, organizationRepository, objectMapper);

        userId = UUID.fromString("55555555-5555-5555-5555-555555555501");
        orgId = UUID.fromString("22222222-2222-2222-2222-222222222201");
        deptId = UUID.fromString("44444444-4444-4444-4444-444444444401");
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void doFilter_shouldPopulateSecurityContext_whenTokenUserAndOrgAreActive() throws Exception {
        String token = jwtService.generateAccessToken(userId, orgId, "admin@alpha.vn", Role.COMPANY_ADMIN, 2);

        UserEntity user = buildUser(userId, orgId, "admin@alpha.vn", Role.COMPANY_ADMIN, UserStatus.ACTIVE, 2);
        OrganizationEntity org = buildOrg(orgId, OrganizationStatus.ACTIVE);

        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(organizationRepository.findById(orgId)).thenReturn(Optional.of(org));
        when(userRepository.findDepartmentIdsByUserId(userId)).thenReturn(List.of(deptId));

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/v1/auth/me");
        req.addHeader("Authorization", "Bearer " + token);
        MockHttpServletResponse res = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(req, res, chain);

        assertThat(res.getStatus()).isEqualTo(200);
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        assertThat(auth).isNotNull();
        assertThat(auth.getPrincipal()).isInstanceOf(UserPrincipal.class);
        UserPrincipal principal = (UserPrincipal) auth.getPrincipal();
        assertThat(principal.userId()).isEqualTo(userId);
        assertThat(principal.orgId()).isEqualTo(orgId);
        assertThat(principal.role()).isEqualTo(Role.COMPANY_ADMIN);
        assertThat(principal.departmentIds()).containsExactly(deptId);
        assertThat(chain.getRequest()).isNotNull();
    }

    @Test
    void doFilter_shouldReturn401Revoked_whenTokenVersionDoesNotMatchDb() throws Exception {
        String oldToken = jwtService.generateAccessToken(userId, orgId, "admin@alpha.vn", Role.COMPANY_ADMIN, 1);
        UserEntity user = buildUser(userId, orgId, "admin@alpha.vn", Role.COMPANY_ADMIN, UserStatus.ACTIVE, 2);

        when(userRepository.findById(userId)).thenReturn(Optional.of(user));

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/v1/auth/me");
        req.addHeader("Authorization", "Bearer " + oldToken);
        MockHttpServletResponse res = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(req, res, chain);

        assertThat(res.getStatus()).isEqualTo(401);
        JsonNode json = objectMapper.readTree(res.getContentAsString());
        assertThat(json.get("error").asText()).isEqualTo("AUTH_TOKEN_REVOKED");
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        assertThat(chain.getRequest()).isNull();
    }

    @Test
    void doFilter_shouldReturn401Revoked_whenUserIsDeactivated() throws Exception {
        String token = jwtService.generateAccessToken(userId, orgId, "admin@alpha.vn", Role.COMPANY_ADMIN, 1);
        UserEntity user = buildUser(userId, orgId, "admin@alpha.vn", Role.COMPANY_ADMIN, UserStatus.DEACTIVATED, 1);

        when(userRepository.findById(userId)).thenReturn(Optional.of(user));

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/v1/auth/me");
        req.addHeader("Authorization", "Bearer " + token);
        MockHttpServletResponse res = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(req, res, chain);

        assertThat(res.getStatus()).isEqualTo(401);
        JsonNode json = objectMapper.readTree(res.getContentAsString());
        assertThat(json.get("error").asText()).isEqualTo("AUTH_TOKEN_REVOKED");
        assertThat(chain.getRequest()).isNull();
    }

    @Test
    void doFilter_shouldReturn403OrgSuspended_whenOrganizationIsSuspended() throws Exception {
        String token = jwtService.generateAccessToken(userId, orgId, "admin@alpha.vn", Role.COMPANY_ADMIN, 1);
        UserEntity user = buildUser(userId, orgId, "admin@alpha.vn", Role.COMPANY_ADMIN, UserStatus.ACTIVE, 1);
        OrganizationEntity suspendedOrg = buildOrg(orgId, OrganizationStatus.SUSPENDED);

        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(organizationRepository.findById(orgId)).thenReturn(Optional.of(suspendedOrg));

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/v1/auth/me");
        req.addHeader("Authorization", "Bearer " + token);
        MockHttpServletResponse res = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(req, res, chain);

        assertThat(res.getStatus()).isEqualTo(403);
        JsonNode json = objectMapper.readTree(res.getContentAsString());
        assertThat(json.get("error").asText()).isEqualTo("ORG_SUSPENDED");
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        assertThat(chain.getRequest()).isNull();
    }

    @Test
    void doFilter_shouldAllowSystemAdminWithoutOrganizationLookup() throws Exception {
        String token = jwtService.generateAccessToken(userId, null, "sys@pulsewiki.io", Role.SYSTEM_ADMIN, 1);
        UserEntity sysAdmin = buildUser(userId, null, "sys@pulsewiki.io", Role.SYSTEM_ADMIN, UserStatus.ACTIVE, 1);

        when(userRepository.findById(userId)).thenReturn(Optional.of(sysAdmin));

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/v1/auth/me");
        req.addHeader("Authorization", "Bearer " + token);
        MockHttpServletResponse res = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(req, res, chain);

        assertThat(res.getStatus()).isEqualTo(200);
        UserPrincipal principal = (UserPrincipal) SecurityContextHolder.getContext().getAuthentication().getPrincipal();
        assertThat(principal.isSystemAdmin()).isTrue();
        assertThat(principal.orgId()).isNull();
        verifyNoInteractions(organizationRepository);
    }

    @Test
    void doFilter_shouldReturn401Expired_whenAccessTokenExpired() throws Exception {
        JwtService pastIssuer = new JwtService(
                new JwtProperties(TEST_SECRET, 60_000L, 60_000L),
                Clock.fixed(Instant.now().minusSeconds(3600), ZoneOffset.UTC)
        );
        String expiredToken = pastIssuer.generateAccessToken(userId, orgId, "admin@alpha.vn", Role.VIEWER, 1);

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/v1/auth/me");
        req.addHeader("Authorization", "Bearer " + expiredToken);
        MockHttpServletResponse res = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(req, res, chain);

        assertThat(res.getStatus()).isEqualTo(401);
        JsonNode json = objectMapper.readTree(res.getContentAsString());
        assertThat(json.get("error").asText()).isEqualTo("AUTH_TOKEN_EXPIRED");
        assertThat(chain.getRequest()).isNull();
    }

    @Test
    void doFilter_shouldPassThroughWithoutAuth_whenAuthorizationHeaderMissing() throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/v1/health");
        MockHttpServletResponse res = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(req, res, chain);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        assertThat(chain.getRequest()).isNotNull();
    }

    private UserEntity buildUser(UUID id, UUID orgId, String email, Role role, UserStatus status, int tv) {
        UserEntity u = new UserEntity();
        u.setId(id);
        u.setOrgId(orgId);
        u.setEmail(email);
        u.setFullName("Test User");
        u.setPasswordHash("hashed");
        u.setRole(role);
        u.setStatus(status);
        u.setTokenVersion(tv);
        return u;
    }

    private OrganizationEntity buildOrg(UUID id, OrganizationStatus status) {
        OrganizationEntity org = new OrganizationEntity();
        org.setId(id);
        org.setName("Alpha Tech");
        org.setSlug("alpha-tech");
        org.setStatus(status);
        return org;
    }
}
