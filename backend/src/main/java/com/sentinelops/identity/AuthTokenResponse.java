package com.sentinelops.identity;

/**
 * Issued access and refresh token pair paired with the authenticated user profile.
 */
public record AuthTokenResponse(
        String tokenType,
        String accessToken,
        long expiresInSeconds,
        String refreshToken,
        long refreshExpiresInSeconds,
        UserProfileResponse user) {

    @Override
    public String toString() {
        return "AuthTokenResponse[tokenType=" + tokenType + ", user=" + user + "]";
    }
}
