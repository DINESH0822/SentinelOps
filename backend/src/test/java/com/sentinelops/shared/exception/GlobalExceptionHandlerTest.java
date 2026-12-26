package com.sentinelops.shared.exception;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sentinelops.shared.config.JacksonConfig;
import com.sentinelops.shared.observability.CorrelationIdFilter;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.security.servlet.SecurityAutoConfiguration;
import org.springframework.boot.autoconfigure.security.servlet.SecurityFilterAutoConfiguration;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@WebMvcTest(
        controllers = GlobalExceptionHandlerTest.ProbeController.class,
        excludeAutoConfiguration = {
            SecurityAutoConfiguration.class,
            SecurityFilterAutoConfiguration.class,
            UserDetailsServiceAutoConfiguration.class
        })
@Import({GlobalExceptionHandler.class, JacksonConfig.class, CorrelationIdFilter.class, GlobalExceptionHandlerTest.ProbeController.class})
@ActiveProfiles("test")
class GlobalExceptionHandlerTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void returnsStructuredValidationError() throws Exception {
        mockMvc.perform(post("/test-probe/validate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.error.details[0].field").value("name"))
                .andExpect(jsonPath("$.correlationId").isNotEmpty());
    }

    @Test
    void returnsDomainErrorWithoutInternalDetails() throws Exception {
        mockMvc.perform(post("/test-probe/domain-error")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value("DUPLICATE_EVENT"))
                .andExpect(jsonPath("$.error.message").value("Event already recorded"));
    }

    @Test
    void sanitizesUnexpectedInternalExceptionMessages() throws Exception {
        mockMvc.perform(post("/test-probe/boom")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value("INTERNAL_ERROR"))
                .andExpect(jsonPath("$.error.message").value("An unexpected internal error occurred"))
                .andExpect(jsonPath("$.error.message", not(containsString("ORA-00942"))));
    }

    @RestController
    @RequestMapping("/test-probe")
    static class ProbeController {

        record ProbeRequest(@NotBlank(message = "must not be blank") String name) {}

        @PostMapping("/validate")
        String validate(@Valid @RequestBody ProbeRequest request) {
            return request.name();
        }

        @PostMapping("/domain-error")
        String domainError() {
            throw new SentinelOpsException(HttpStatus.CONFLICT, "DUPLICATE_EVENT", "Event already recorded");
        }

        @PostMapping("/boom")
        String boom() {
            throw new IllegalStateException("Internal Oracle trace ORA-00942 password=secret");
        }
    }
}
