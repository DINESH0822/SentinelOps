package com.sentinelops.shared.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import org.junit.jupiter.api.Test;

class JwtTokenServiceTest {

    private static String randomSecret() {
        byte[] bytes = new byte[48];
        new SecureRandom().nextBytes(bytes);
        return Base64.getEncoder().encodeToString(bytes);
    }

    private static JwtProperties buildProps(String secret, long accessSeconds) {
        JwtProperties props = new JwtProperties();
        props.setSecret(secret);
        props.setAccessExpirationSeconds(accessSeconds);
        props.setRefreshExpirationSeconds(3600);
        props.setIssuer("sentinelops");
        return props;
    }

    @Test
    void issuesAndValidatesTokenWithClaimsAndRoles() {
        JwtTokenService service = new JwtTokenService(buildProps(randomSecret(), 300));
        String token = service.generateAccessToken(42L, "analyst.one", List.of("SECURITY_ANALYST", "VIEWER"));

        AuthenticatedUser user = service.parseAndValidate(token);
        assertThat(user.userId()).isEqualTo(42L);
        assertThat(user.username()).isEqualTo("analyst.one");
        assertThat(user.roles()).containsExactly("SECURITY_ANALYST", "VIEWER");
    }

    @Test
    void rejectsExpiredToken() {
        String secret = randomSecret();
        JwtTokenService service = new JwtTokenService(buildProps(secret, 300));

        String expired = Jwts.builder()
                .issuer("sentinelops")
                .subject("analyst.one")
                .issuedAt(Date.from(Instant.now().minusSeconds(600)))
                .expiration(Date.from(Instant.now().minusSeconds(60)))
                .claim("uid", 42L)
                .claim("roles", List.of("VIEWER"))
                .signWith(Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8)), Jwts.SIG.HS256)
                .compact();

        assertThatThrownBy(() -> service.parseAndValidate(expired))
                .isInstanceOf(JwtValidationException.class);
    }

    @Test
    void rejectsTamperedTokenAndInvalidSignature() {
        JwtTokenService primary = new JwtTokenService(buildProps(randomSecret(), 300));
        JwtTokenService other = new JwtTokenService(buildProps(randomSecret(), 300));

        String token = primary.generateAccessToken(7L, "viewer.user", List.of("VIEWER"));
        String[] parts = token.split("\\.");
        String tamperedPayload = Base64.getUrlEncoder().withoutPadding()
                .encodeToString("{\"sub\":\"admin\",\"uid\":1,\"roles\":[\"ADMIN\"],\"iss\":\"sentinelops\"}"
                        .getBytes(StandardCharsets.UTF_8));
        String tamperedToken = parts[0] + "." + tamperedPayload + "." + parts[2];

        assertThatThrownBy(() -> primary.parseAndValidate(tamperedToken))
                .isInstanceOf(JwtValidationException.class);

        String foreignToken = other.generateAccessToken(7L, "viewer.user", List.of("VIEWER"));
        assertThatThrownBy(() -> primary.parseAndValidate(foreignToken))
                .isInstanceOf(JwtValidationException.class);

        assertThatThrownBy(() -> primary.parseAndValidate("not.a.jwt"))
                .isInstanceOf(JwtValidationException.class);
    }

    @Test
    void rejectsMissingOrShortJwtSecretOnStartup() {
        assertThatThrownBy(() -> new JwtTokenService(buildProps("", 300)))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new JwtTokenService(buildProps("short-key", 300)))
                .isInstanceOf(IllegalStateException.class);
    }
}
