package com.sentinelops.shared.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;

class SensitiveDataRedactorTest {

    @Test
    void redactsSensitiveKeysRecursivelyWhilePreservingSafeMetadata() {
        Map<String, Object> raw = Map.of(
                "reason", "invalid_credentials",
                "password", "plain-pass-value",
                "passwordHash", "bcrypt-hash-value",
                "refreshToken", "raw-refresh-token",
                "nested", Map.of(
                        "jwtSecret", "raw-secret",
                        "familyId", "fam-123"));

        Map<String, Object> sanitized = SensitiveDataRedactor.sanitizeMap(raw);

        assertThat(sanitized.get("reason")).isEqualTo("invalid_credentials");
        assertThat(sanitized.get("password")).isEqualTo("[REDACTED]");
        assertThat(sanitized.get("passwordHash")).isEqualTo("[REDACTED]");
        assertThat(sanitized.get("refreshToken")).isEqualTo("[REDACTED]");

        @SuppressWarnings("unchecked")
        Map<String, Object> nested = (Map<String, Object>) sanitized.get("nested");
        assertThat(nested.get("jwtSecret")).isEqualTo("[REDACTED]");
        assertThat(nested.get("familyId")).isEqualTo("fam-123");
    }
}
