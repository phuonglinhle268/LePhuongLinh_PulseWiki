package com.pulsewiki.auth.security;

import com.pulsewiki.auth.model.enums.Role;
import com.pulsewiki.auth.model.enums.TokenType;
import com.pulsewiki.common.exception.ApiException;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtBuilder;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;

@Service
public class JwtService {

    private static final String CLAIM_ORG_ID = "org_id";
    private static final String CLAIM_EMAIL = "email";
    private static final String CLAIM_ROLE = "role";
    private static final String CLAIM_TOKEN_VERSION = "tv";
    private static final String CLAIM_TOKEN_TYPE = "type";

    private final JwtProperties properties;
    private final Clock clock;
    private final SecretKey signingKey;

    public JwtService(JwtProperties properties, Clock clock) {
        if (properties.secret() == null || properties.secret().getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalArgumentException("pulsewiki.jwt.secret must be at least 32 bytes for HS256");
        }
        this.properties = properties;
        this.clock = clock;
        this.signingKey = Keys.hmacShaKeyFor(properties.secret().getBytes(StandardCharsets.UTF_8));
    }

    public String generateAccessToken(UUID userId, UUID orgId, String email, Role role, int tokenVersion) {
        return buildToken(userId, orgId, email, role, tokenVersion, TokenType.ACCESS, properties.accessExpirationMs());
    }

    public String generateRefreshToken(UUID userId, UUID orgId, String email, Role role, int tokenVersion) {
        return buildToken(userId, orgId, email, role, tokenVersion, TokenType.REFRESH, properties.refreshExpirationMs());
    }

    public long getAccessExpirationSeconds() {
        return properties.accessExpirationMs() / 1000L;
    }

    public JwtClaims parseAndValidate(String token, TokenType expectedType) {
        if (token == null || token.isBlank()) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "AUTH_TOKEN_REVOKED", "Token xác thực không hợp lệ.");
        }
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(signingKey)
                    .clock(() -> Date.from(clock.instant()))
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();

            String tokenTypeStr = claims.get(CLAIM_TOKEN_TYPE, String.class);
            TokenType actualType = TokenType.valueOf(tokenTypeStr);
            if (actualType != expectedType) {
                throw new ApiException(HttpStatus.UNAUTHORIZED, "AUTH_TOKEN_REVOKED", "Loại token không hợp lệ.");
            }

            UUID userId = UUID.fromString(claims.getSubject());
            String orgIdRaw = claims.get(CLAIM_ORG_ID, String.class);
            UUID orgId = (orgIdRaw == null || orgIdRaw.isBlank()) ? null : UUID.fromString(orgIdRaw);
            String email = claims.get(CLAIM_EMAIL, String.class);
            Role role = Role.valueOf(claims.get(CLAIM_ROLE, String.class));
            Number tvNum = claims.get(CLAIM_TOKEN_VERSION, Number.class);
            if (tvNum == null) {
                throw new ApiException(HttpStatus.UNAUTHORIZED, "AUTH_TOKEN_REVOKED", "Token thiếu phiên bản xác thực.");
            }

            return new JwtClaims(
                    userId,
                    orgId,
                    email,
                    role,
                    tvNum.intValue(),
                    actualType,
                    claims.getIssuedAt().toInstant(),
                    claims.getExpiration().toInstant()
            );
        } catch (ExpiredJwtException ex) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "AUTH_TOKEN_EXPIRED", "Phiên đăng nhập đã hết hạn.");
        } catch (ApiException ex) {
            throw ex;
        } catch (JwtException | IllegalArgumentException ex) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "AUTH_TOKEN_REVOKED", "Token xác thực không hợp lệ.");
        }
    }

    private String buildToken(
            UUID userId,
            UUID orgId,
            String email,
            Role role,
            int tokenVersion,
            TokenType tokenType,
            long expirationMs
    ) {
        Instant now = clock.instant();
        Instant exp = now.plusMillis(expirationMs);

        JwtBuilder builder = Jwts.builder()
                .subject(userId.toString())
                .claim(CLAIM_EMAIL, email)
                .claim(CLAIM_ROLE, role.name())
                .claim(CLAIM_TOKEN_VERSION, tokenVersion)
                .claim(CLAIM_TOKEN_TYPE, tokenType.name())
                .issuedAt(Date.from(now))
                .expiration(Date.from(exp));

        if (orgId != null) {
            builder.claim(CLAIM_ORG_ID, orgId.toString());
        }

        return builder.signWith(signingKey).compact();
    }
}
