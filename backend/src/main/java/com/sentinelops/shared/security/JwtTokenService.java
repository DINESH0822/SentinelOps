package com.sentinelops.shared.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import javax.crypto.SecretKey;
import org.springframework.stereotype.Service;

/**
 * Issues and validates HS256 JWT access tokens using a configured 256-bit+ HMAC secret.
 */
@Service
public class JwtTokenService {

    private static final int MIN_SECRET_BYTES = 32;

    private final JwtProperties properties;
    private final SecretKey signingKey;

    public JwtTokenService(JwtProperties properties) {
        this.properties = properties;
        this.signingKey = buildSigningKey(properties.getSecret());
        if (properties.getAccessExpirationSeconds() <= 0) {
            throw new IllegalStateException("JWT access expiration must be positive");
        }
        if (properties.getRefreshExpirationSeconds() <= 0) {
            throw new IllegalStateException("JWT refresh expiration must be positive");
        }
    }

    public String generateAccessToken(Long userId, String username, Collection<String> roles) {
        Instant now = Instant.now();
        Instant expiresAt = now.plusSeconds(properties.getAccessExpirationSeconds());
        List<String> roleList = roles == null ? List.of() : List.copyOf(roles);
        return Jwts.builder()
                .id(UUID.randomUUID().toString())
                .issuer(properties.getIssuer())
                .subject(username)
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiresAt))
                .claim("uid", userId)
                .claim("roles", roleList)
                .signWith(signingKey, Jwts.SIG.HS256)
                .compact();
    }

    public AuthenticatedUser parseAndValidate(String token) {
        if (token == null || token.isBlank()) {
            throw new JwtValidationException("Access token is missing");
        }
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(signingKey)
                    .requireIssuer(properties.getIssuer())
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();

            String username = claims.getSubject();
            Number uidClaim = claims.get("uid", Number.class);
            Object rawRoles = claims.get("roles");

            if (username == null || username.isBlank() || uidClaim == null || uidClaim.longValue() <= 0) {
                throw new JwtValidationException("Access token is missing required identity claims");
            }
            if (!(rawRoles instanceof Collection<?> roleCollection)) {
                throw new JwtValidationException("Access token is missing role claims");
            }

            List<String> roles = roleCollection.stream()
                    .filter(String.class::isInstance)
                    .map(String.class::cast)
                    .filter(r -> !r.isBlank())
                    .toList();

            return new AuthenticatedUser(uidClaim.longValue(), username, roles);
        } catch (JwtValidationException ex) {
            throw ex;
        } catch (JwtException | IllegalArgumentException ex) {
            throw new JwtValidationException("Invalid or expired access token", ex);
        }
    }

    public long getAccessExpirationSeconds() {
        return properties.getAccessExpirationSeconds();
    }

    public long getRefreshExpirationSeconds() {
        return properties.getRefreshExpirationSeconds();
    }

    private static SecretKey buildSigningKey(String rawSecret) {
        if (rawSecret == null || rawSecret.isBlank()) {
            throw new IllegalStateException("JWT_SECRET environment variable must be configured");
        }
        byte[] secretBytes = rawSecret.getBytes(StandardCharsets.UTF_8);
        if (secretBytes.length < MIN_SECRET_BYTES) {
            throw new IllegalStateException("JWT_SECRET must be at least 32 bytes (256 bits) for HS256");
        }
        return Keys.hmacShaKeyFor(secretBytes);
    }
}
