package com.sentinelops.shared.exception;

import java.util.List;

/**
 * Standardized error payload included when an API request fails.
 */
public record ApiError(
        String code,
        String message,
        List<FieldViolation> details) {

    public ApiError(String code, String message) {
        this(code, message, List.of());
    }

    public record FieldViolation(String field, String message) {}
}
