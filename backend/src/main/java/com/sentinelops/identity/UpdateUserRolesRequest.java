package com.sentinelops.identity;

import jakarta.validation.constraints.NotEmpty;
import java.util.Set;

/**
 * Administrative request to replace a user's RBAC roles.
 */
public record UpdateUserRolesRequest(
        @NotEmpty(message = "At least one role is required")
        Set<RoleName> roles) {}
