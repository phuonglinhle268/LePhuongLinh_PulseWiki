package com.pulsewiki.auth.security;

import com.pulsewiki.auth.model.enums.Role;
import com.pulsewiki.common.exception.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public record UserPrincipal(
        UUID userId,
        UUID orgId,
        String email,
        String fullName,
        Role role,
        int tokenVersion,
        Set<UUID> departmentIds
) {
    public UserPrincipal {
        departmentIds = departmentIds == null ? Set.of() : Set.copyOf(departmentIds);
    }

    public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority("ROLE_" + role.name()));
    }

    public boolean isSystemAdmin() {
        return role == Role.SYSTEM_ADMIN;
    }

    public static UserPrincipal current() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof UserPrincipal principal)) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "AUTH_TOKEN_REVOKED", "Phiên đăng nhập không hợp lệ.");
        }
        return principal;
    }
}
