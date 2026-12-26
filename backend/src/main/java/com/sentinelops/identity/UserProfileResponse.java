package com.sentinelops.identity;

import java.time.Instant;
import java.util.List;

/**
 * Public account profile DTO excluding password hashes and internal persistence metadata.
 */
public record UserProfileResponse(
        Long id,
        String username,
        String email,
        String fullName,
        UserStatus status,
        List<String> roles,
        Instant createdAt,
        Instant lastLoginAt) {

    public static UserProfileResponse from(User user) {
        List<String> roleNames = user.getRoles().stream()
                .map(role -> role.getName().name())
                .sorted()
                .toList();
        return new UserProfileResponse(
                user.getId(),
                user.getUsername(),
                user.getEmail(),
                user.getFullName(),
                user.getStatus(),
                roleNames,
                user.getCreatedAt(),
                user.getLastLoginAt());
    }
}
