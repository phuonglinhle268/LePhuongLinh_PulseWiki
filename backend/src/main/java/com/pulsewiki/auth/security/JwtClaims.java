package com.pulsewiki.auth.security;

import com.pulsewiki.auth.model.enums.Role;
import com.pulsewiki.auth.model.enums.TokenType;

import java.time.Instant;
import java.util.UUID;

public record JwtClaims(
        UUID userId,
        UUID orgId,
        String email,
        Role role,
        int tokenVersion,
        TokenType tokenType,
        Instant issuedAt,
        Instant expiresAt
) {
}
