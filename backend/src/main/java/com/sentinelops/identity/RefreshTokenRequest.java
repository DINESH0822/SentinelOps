package com.sentinelops.identity;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Refresh token exchange or revocation request DTO.
 */
public record RefreshTokenRequest(
        @NotBlank(message = "Refresh token is required")
        @Size(min = 16, max = 512, message = "Refresh token format is invalid")
        String refreshToken) {

    @Override
    public String toString() {
        return "RefreshTokenRequest[redacted]";
    }
}
