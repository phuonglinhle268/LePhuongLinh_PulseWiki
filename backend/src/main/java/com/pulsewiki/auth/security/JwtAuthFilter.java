package com.pulsewiki.auth.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pulsewiki.auth.model.entity.OrganizationEntity;
import com.pulsewiki.auth.model.entity.UserEntity;
import com.pulsewiki.auth.model.enums.OrganizationStatus;
import com.pulsewiki.auth.model.enums.Role;
import com.pulsewiki.auth.model.enums.TokenType;
import com.pulsewiki.auth.model.enums.UserStatus;
import com.pulsewiki.auth.repository.OrganizationRepository;
import com.pulsewiki.auth.repository.UserRepository;
import com.pulsewiki.common.dto.response.ApiErrorResponse;
import com.pulsewiki.common.exception.ApiException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

public class JwtAuthFilter extends OncePerRequestFilter {

    private static final String BEARER_PREFIX = "Bearer ";

    private final JwtService jwtService;
    private final UserRepository userRepository;
    private final OrganizationRepository organizationRepository;
    private final ObjectMapper objectMapper;

    public JwtAuthFilter(
            JwtService jwtService,
            UserRepository userRepository,
            OrganizationRepository organizationRepository,
            ObjectMapper objectMapper
    ) {
        this.jwtService = jwtService;
        this.userRepository = userRepository;
        this.organizationRepository = organizationRepository;
        this.objectMapper = objectMapper;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        String authHeader = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (authHeader == null || !authHeader.startsWith(BEARER_PREFIX)) {
            filterChain.doFilter(request, response);
            return;
        }

        String token = authHeader.substring(BEARER_PREFIX.length()).trim();
        JwtClaims claims;
        try {
            claims = jwtService.parseAndValidate(token, TokenType.ACCESS);
        } catch (ApiException ex) {
            writeError(response, ex.getStatus(), ex.getErrorCode(), ex.getMessage());
            return;
        }

        UserEntity user = userRepository.findById(claims.userId()).orElse(null);
        if (user == null
                || user.getStatus() != UserStatus.ACTIVE
                || user.getTokenVersion() != claims.tokenVersion()) {
            writeError(
                    response,
                    HttpStatus.UNAUTHORIZED,
                    "AUTH_TOKEN_REVOKED",
                    "Phiên đăng nhập đã bị thu hồi hoặc tài khoản đã bị vô hiệu hóa."
            );
            return;
        }

        if (user.getRole() != Role.SYSTEM_ADMIN) {
            if (user.getOrgId() == null) {
                writeError(response, HttpStatus.FORBIDDEN, "ORG_SUSPENDED", "Không gian công ty không hợp lệ.");
                return;
            }
            OrganizationEntity org = organizationRepository.findById(user.getOrgId()).orElse(null);
            if (org == null || org.getStatus() != OrganizationStatus.ACTIVE) {
                writeError(
                        response,
                        HttpStatus.FORBIDDEN,
                        "ORG_SUSPENDED",
                        "Không gian công ty đang bị tạm ngưng hoạt động."
                );
                return;
            }
        }

        Set<UUID> departmentIds = user.getRole() == Role.SYSTEM_ADMIN
                ? Set.of()
                : new HashSet<>(userRepository.findDepartmentIdsByUserId(user.getId()));

        UserPrincipal principal = new UserPrincipal(
                user.getId(),
                user.getOrgId(),
                user.getEmail(),
                user.getFullName(),
                user.getRole(),
                user.getTokenVersion(),
                departmentIds
        );

        UsernamePasswordAuthenticationToken authentication =
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities());
        SecurityContextHolder.getContext().setAuthentication(authentication);

        filterChain.doFilter(request, response);
    }

    private void writeError(HttpServletResponse response, HttpStatus status, String errorCode, String message)
            throws IOException {
        SecurityContextHolder.clearContext();
        response.setStatus(status.value());
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        ApiErrorResponse body = ApiErrorResponse.of(status.value(), errorCode, message);
        objectMapper.writeValue(response.getWriter(), body);
    }
}
