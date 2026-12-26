package com.sentinelops.shared.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sentinelops.shared.exception.ApiError;
import com.sentinelops.shared.observability.CorrelationIdFilter;
import com.sentinelops.shared.response.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

/**
 * Returns standardized HTTP 403 JSON responses when an authenticated user lacks required permissions.
 */
@Component
public class RestAccessDeniedHandler implements AccessDeniedHandler {

    private final ObjectMapper objectMapper;

    public RestAccessDeniedHandler(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public void handle(
            HttpServletRequest request,
            HttpServletResponse response,
            AccessDeniedException accessDeniedException)
            throws IOException {
        response.setStatus(HttpStatus.FORBIDDEN.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        objectMapper.writeValue(
                response.getOutputStream(),
                ApiResponse.fail(
                        new ApiError("ACCESS_DENIED", "You do not have permission to perform this operation"),
                        CorrelationIdFilter.currentOrGenerated()));
    }
}
