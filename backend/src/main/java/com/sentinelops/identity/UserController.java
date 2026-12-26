package com.sentinelops.identity;

import com.sentinelops.shared.config.OpenApiConfig;
import com.sentinelops.shared.observability.CorrelationIdFilter;
import com.sentinelops.shared.response.ApiResponse;
import com.sentinelops.shared.security.AuthenticatedUser;
import com.sentinelops.shared.security.ClientIpResolver;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Endpoints for inspecting the current user profile and administering roles/statuses (ADMIN only).
 */
@RestController
@RequestMapping("/api/v1/users")
@Tag(name = "Users", description = "Current operator profile and administrative user governance")
@SecurityRequirement(name = OpenApiConfig.BEARER_SCHEME_NAME)
public class UserController {

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    @GetMapping("/me")
    @Operation(summary = "Get current authenticated user", description = "Returns the authenticated operator profile")
    @ApiResponses({
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Profile returned"),
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "Authentication required")
    })
    public ApiResponse<UserProfileResponse> getCurrentUser(@AuthenticationPrincipal AuthenticatedUser actor) {
        return ApiResponse.ok(userService.getProfile(actor.userId()), CorrelationIdFilter.currentOrGenerated());
    }

    @PatchMapping("/{id}/roles")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Assign user roles", description = "Replaces assigned roles for a user (ADMIN only)")
    @ApiResponses({
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Roles updated"),
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "Authentication required"),
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403", description = "ADMIN role required"),
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "User not found")
    })
    public ApiResponse<UserProfileResponse> updateRoles(
            @PathVariable Long id,
            @Valid @RequestBody UpdateUserRolesRequest request,
            @AuthenticationPrincipal AuthenticatedUser actor,
            HttpServletRequest servletRequest) {
        UserProfileResponse updated = userService.updateRoles(
                id,
                request.roles(),
                actor,
                ClientIpResolver.resolve(servletRequest));
        return ApiResponse.ok(updated, CorrelationIdFilter.currentOrGenerated());
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Update user account status", description = "Updates user status and revokes tokens if disabled/locked (ADMIN only)")
    @ApiResponses({
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Status updated"),
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "Authentication required"),
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403", description = "ADMIN role required"),
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "User not found")
    })
    public ApiResponse<UserProfileResponse> updateStatus(
            @PathVariable Long id,
            @Valid @RequestBody UpdateUserStatusRequest request,
            @AuthenticationPrincipal AuthenticatedUser actor,
            HttpServletRequest servletRequest) {
        UserProfileResponse updated = userService.updateStatus(
                id,
                request.status(),
                actor,
                ClientIpResolver.resolve(servletRequest));
        return ApiResponse.ok(updated, CorrelationIdFilter.currentOrGenerated());
    }
}
