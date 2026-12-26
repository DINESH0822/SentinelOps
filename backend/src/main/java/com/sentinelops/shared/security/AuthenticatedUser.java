package com.sentinelops.shared.security;

import java.util.List;

/**
 * Immutable authenticated principal stored in Spring SecurityContext after JWT validation.
 */
public record AuthenticatedUser(
        Long userId,
        String username,
        List<String> roles) {

    public AuthenticatedUser {
        roles = roles != null ? List.copyOf(roles) : List.of();
    }
}
