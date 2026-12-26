package com.sentinelops.shared.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Authentication protection thresholds under sentinelops.security.auth.
 */
@ConfigurationProperties(prefix = "sentinelops.security.auth")
public class AuthSecurityProperties {

    private int maxFailedLoginAttempts = 5;

    public int getMaxFailedLoginAttempts() {
        return maxFailedLoginAttempts;
    }

    public void setMaxFailedLoginAttempts(int maxFailedLoginAttempts) {
        this.maxFailedLoginAttempts = maxFailedLoginAttempts;
    }
}
