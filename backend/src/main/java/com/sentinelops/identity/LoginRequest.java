package com.sentinelops.identity;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Authentication request DTO accepting username or email and raw password.
 */
public record LoginRequest(
        @NotBlank(message = "Username or email is required")
        @Size(max = 160, message = "Identifier must not exceed 160 characters")
        String usernameOrEmail,

        @NotBlank(message = "Password is required")
        @Size(max = 128, message = "Password must not exceed 128 characters")
        String password) {

    public LoginRequest {
        usernameOrEmail = usernameOrEmail != null ? usernameOrEmail.trim() : null;
    }

    @Override
    public String toString() {
        return "LoginRequest[usernameOrEmail=" + usernameOrEmail + "]";
    }
}
