package com.sentinelops.shared.security;

import org.springframework.security.core.AuthenticationException;

/**
 * Raised when a Bearer JWT is malformed, expired, unsigned, or fails signature verification.
 */
public class JwtValidationException extends AuthenticationException {

    public JwtValidationException(String message) {
        super(message);
    }

    public JwtValidationException(String message, Throwable cause) {
        super(message, cause);
    }
}
