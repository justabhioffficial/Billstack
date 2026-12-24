package com.billstack.security;

import io.jsonwebtoken.*;
import io.jsonwebtoken.security.Keys;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Arrays;
import java.util.Date;
import java.util.UUID;

@Component
public class JwtTokenProvider {

    private static final Logger log = LoggerFactory.getLogger(JwtTokenProvider.class);
    public static final String TOKEN_TYPE_ACCESS = "access";
    public static final String TOKEN_TYPE_REFRESH = "refresh";

    private final SecretKey key;
    private final long expirationMs;
    private final long refreshExpirationMs;

    public JwtTokenProvider(
            @Value("${billstack.jwt.secret:}") String secret,
            @Value("${billstack.jwt.expiration-ms:86400000}") long expirationMs,
            @Value("${billstack.jwt.refresh-expiration-ms:604800000}") long refreshExpirationMs,
            Environment env
    ) {
        boolean isDev = Arrays.asList(env.getActiveProfiles()).contains("dev");
        String resolvedSecret = secret;
        if (resolvedSecret == null || resolvedSecret.isBlank()) {
            if (isDev) {
                throw new IllegalStateException("JWT secret is missing. Configure billstack.jwt.secret or JWT_SECRET.");
            }
            throw new IllegalStateException("JWT_SECRET environment variable must be configured in non-development environments.");
        }
        byte[] keyBytes = resolvedSecret.getBytes(StandardCharsets.UTF_8);
        if (keyBytes.length < 32) {
            throw new IllegalStateException("JWT secret must be at least 32 bytes (256 bits) long.");
        }
        this.key = Keys.hmacShaKeyFor(keyBytes);
        this.expirationMs = expirationMs;
        this.refreshExpirationMs = refreshExpirationMs;
    }

    public String generateAccessToken(UserPrincipal userPrincipal) {
        Date now = new Date();
        Date expiryDate = new Date(now.getTime() + expirationMs);

        return Jwts.builder()
                .id(UUID.randomUUID().toString())
                .subject(userPrincipal.getId())
                .claim("email", userPrincipal.getUsername())
                .claim("type", TOKEN_TYPE_ACCESS)
                .issuedAt(now)
                .expiration(expiryDate)
                .signWith(key)
                .compact();
    }

    public String generateRefreshToken(UserPrincipal userPrincipal) {
        Date now = new Date();
        Date expiryDate = new Date(now.getTime() + refreshExpirationMs);

        return Jwts.builder()
                .id(UUID.randomUUID().toString())
                .subject(userPrincipal.getId())
                .claim("type", TOKEN_TYPE_REFRESH)
                .issuedAt(now)
                .expiration(expiryDate)
                .signWith(key)
                .compact();
    }

    public Claims parseClaims(String token) {
        return Jwts.parser()
                .verifyWith(key)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    public String getUserIdFromToken(String token) {
        return parseClaims(token).getSubject();
    }

    public String getTokenIdFromToken(String token) {
        return parseClaims(token).getId();
    }

    public Instant getIssuedAtFromToken(String token) {
        Date issuedAt = parseClaims(token).getIssuedAt();
        return issuedAt != null ? issuedAt.toInstant() : null;
    }

    public Instant getExpirationFromToken(String token) {
        Date exp = parseClaims(token).getExpiration();
        return exp != null ? exp.toInstant() : null;
    }

    public String getTokenType(String token) {
        return parseClaims(token).get("type", String.class);
    }

    public boolean validateToken(String authToken) {
        try {
            parseClaims(authToken);
            return true;
        } catch (JwtException | IllegalArgumentException ex) {
            log.debug("Invalid JWT token: {}", ex.getMessage());
        }
        return false;
    }

    public boolean validateAccessToken(String authToken) {
        try {
            Claims claims = parseClaims(authToken);
            String type = claims.get("type", String.class);
            // Reject refresh tokens on API endpoints
            return TOKEN_TYPE_ACCESS.equals(type);
        } catch (JwtException | IllegalArgumentException ex) {
            log.debug("Invalid access JWT token: {}", ex.getMessage());
        }
        return false;
    }

    public boolean validateRefreshToken(String authToken) {
        try {
            Claims claims = parseClaims(authToken);
            String type = claims.get("type", String.class);
            return TOKEN_TYPE_REFRESH.equals(type);
        } catch (JwtException | IllegalArgumentException ex) {
            log.debug("Invalid refresh JWT token: {}", ex.getMessage());
        }
        return false;
    }

    public long getExpirationMs() { return expirationMs; }
    public long getRefreshExpirationMs() { return refreshExpirationMs; }
}
