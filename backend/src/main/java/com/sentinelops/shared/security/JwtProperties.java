package com.sentinelops.shared.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * JWT configuration bound from environment variables under sentinelops.security.jwt.
 */
@ConfigurationProperties(prefix = "sentinelops.security.jwt")
public class JwtProperties {

    private String secret;
    private long accessExpirationSeconds = 900;
    private long refreshExpirationSeconds = 604800;
    private String issuer = "sentinelops";

    public String getSecret() {
        return secret;
    }

    public void setSecret(String secret) {
        this.secret = secret;
    }

    public long getAccessExpirationSeconds() {
        return accessExpirationSeconds;
    }

    public void setAccessExpirationSeconds(long accessExpirationSeconds) {
        this.accessExpirationSeconds = accessExpirationSeconds;
    }

    public long getRefreshExpirationSeconds() {
        return refreshExpirationSeconds;
    }

    public void setRefreshExpirationSeconds(long refreshExpirationSeconds) {
        this.refreshExpirationSeconds = refreshExpirationSeconds;
    }

    public String getIssuer() {
        return issuer;
    }

    public void setIssuer(String issuer) {
        this.issuer = issuer;
    }
}
