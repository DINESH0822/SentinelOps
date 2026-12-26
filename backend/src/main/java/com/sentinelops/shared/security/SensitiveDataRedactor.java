package com.sentinelops.shared.security;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Redacts passwords, tokens, and secrets before persisting structured metadata into audit logs.
 */
public final class SensitiveDataRedactor {

    private static final String REDACTED = "[REDACTED]";
    private static final List<String> SENSITIVE_KEY_FRAGMENTS = List.of(
            "password",
            "pass",
            "secret",
            "token",
            "jwt",
            "authorization",
            "apikey",
            "api_key",
            "credential",
            "hash");

    private SensitiveDataRedactor() {}

    public static Map<String, Object> sanitizeMap(Map<String, ?> source) {
        if (source == null || source.isEmpty()) {
            return Map.of();
        }
        Map<String, Object> sanitized = new LinkedHashMap<>();
        for (Map.Entry<String, ?> entry : source.entrySet()) {
            String key = entry.getKey();
            if (key == null) {
                continue;
            }
            if (isSensitiveKey(key)) {
                sanitized.put(key, REDACTED);
            } else {
                sanitized.put(key, sanitizeValue(entry.getValue()));
            }
        }
        return sanitized;
    }

    private static Object sanitizeValue(Object value) {
        if (value instanceof Map<?, ?> nestedMap) {
            Map<String, Object> converted = new LinkedHashMap<>();
            for (Map.Entry<?, ?> nestedEntry : nestedMap.entrySet()) {
                if (nestedEntry.getKey() != null) {
                    converted.put(String.valueOf(nestedEntry.getKey()), nestedEntry.getValue());
                }
            }
            return sanitizeMap(converted);
        }
        if (value instanceof String str) {
            String trimmed = str.replaceAll("[\\r\\n]+", " ");
            return trimmed.length() > 512 ? trimmed.substring(0, 512) : trimmed;
        }
        return value;
    }

    private static boolean isSensitiveKey(String key) {
        String lower = key.toLowerCase(Locale.ROOT);
        for (String fragment : SENSITIVE_KEY_FRAGMENTS) {
            if (lower.contains(fragment)) {
                return true;
            }
        }
        return false;
    }
}
