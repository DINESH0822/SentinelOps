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
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;

/**
 * Returns standardized HTTP 401 JSON responses when unauthenticated or invalid-token requests hit protected routes.
 */
@Component
public class RestAuthenticationEntryPoint implements AuthenticationEntryPoint {

    public static final String JWT_ERROR_ATTRIBUTE = "sentinelops.jwt.error";

    private final ObjectMapper objectMapper;

    public RestAuthenticationEntryPoint(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public void commence(
            HttpServletRequest request,
            HttpServletResponse response,
            AuthenticationException authException)
            throws IOException {
        Object jwtError = request.getAttribute(JWT_ERROR_ATTRIBUTE);
        String code = jwtError != null ? "INVALID_TOKEN" : "AUTHENTICATION_REQUIRED";
        String message = jwtError != null
                ? jwtError.toString()
                : "Authentication is required to access this resource";

        response.setStatus(HttpStatus.UNAUTHORIZED.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        objectMapper.writeValue(
                response.getOutputStream(),
                ApiResponse.fail(new ApiError(code, message), CorrelationIdFilter.currentOrGenerated()));
    }
}
