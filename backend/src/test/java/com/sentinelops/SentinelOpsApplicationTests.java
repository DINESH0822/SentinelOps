package com.sentinelops;

import static org.assertj.core.api.Assertions.assertThat;

import com.sentinelops.shared.observability.CorrelationIdFilter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class SentinelOpsApplicationTests {

    @Autowired
    private TestRestTemplate restTemplate;

    @Test
    void actuatorHealthReportsUpAndEchoesCorrelationId() {
        HttpHeaders headers = new HttpHeaders();
        headers.set(CorrelationIdFilter.CORRELATION_HEADER, "phase0-smoke-check_01");

        ResponseEntity<Map<String, Object>> response = restTemplate.exchange(
                "/actuator/health",
                HttpMethod.GET,
                new HttpEntity<>(headers),
                new ParameterizedTypeReference<>() {});

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).containsEntry("status", "UP");
        assertThat(response.getHeaders().getFirst(CorrelationIdFilter.CORRELATION_HEADER))
                .isEqualTo("phase0-smoke-check_01");
    }

    @Test
    void correlationFilterReplacesUnsafeOrMissingCorrelationIds() {
        HttpHeaders unsafeHeaders = new HttpHeaders();
        unsafeHeaders.set(CorrelationIdFilter.CORRELATION_HEADER, "bad value with spaces/../../etc");

        ResponseEntity<Map<String, Object>> response = restTemplate.exchange(
                "/actuator/health",
                HttpMethod.GET,
                new HttpEntity<>(unsafeHeaders),
                new ParameterizedTypeReference<>() {});

        String generated = response.getHeaders().getFirst(CorrelationIdFilter.CORRELATION_HEADER);
        assertThat(generated).isNotBlank();
        assertThat(generated).matches("^[A-Za-z0-9_-]{1,64}$");
        assertThat(generated).isNotEqualTo("bad value with spaces/../../etc");
    }

    @Test
    void defaultConfigurationTargetsPort8083WithSafeErrorDefaults() throws IOException {
        String baseConfig = Files.readString(Path.of("src/main/resources/application.yml"));
        assertThat(baseConfig).contains("port: ${SERVER_PORT:8083}");
        assertThat(baseConfig).contains("include-stacktrace: never");
        assertThat(baseConfig).contains("write-dates-as-timestamps: false");
    }
}
