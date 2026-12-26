package com.sentinelops.shared.security;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Resolves bounded remote client address from the servlet connection without trusting arbitrary headers.
 */
public final class ClientIpResolver {

    private static final int MAX_IP_LENGTH = 64;

    private ClientIpResolver() {}

    public static String resolve(HttpServletRequest request) {
        if (request == null || request.getRemoteAddr() == null) {
            return "unknown";
        }
        String addr = request.getRemoteAddr().trim();
        return addr.length() > MAX_IP_LENGTH ? addr.substring(0, MAX_IP_LENGTH) : addr;
    }

    public static String resolveUserAgent(HttpServletRequest request) {
        if (request == null) {
            return null;
        }
        String ua = request.getHeader("User-Agent");
        if (ua == null || ua.isBlank()) {
            return null;
        }
        String cleaned = ua.replaceAll("[\\r\\n]+", " ").trim();
        return cleaned.length() > 255 ? cleaned.substring(0, 255) : cleaned;
    }
}
