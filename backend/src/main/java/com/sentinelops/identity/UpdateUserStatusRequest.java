package com.sentinelops.identity;

import jakarta.validation.constraints.NotNull;

/**
 * Administrative request to update a user's account lifecycle status.
 */
public record UpdateUserStatusRequest(
        @NotNull(message = "Account status is required")
        UserStatus status) {}
