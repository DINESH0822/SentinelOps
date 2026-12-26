package com.sentinelops.identity;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sentinelops.audit.AuditController;
import com.sentinelops.audit.AuditService;
import com.sentinelops.shared.config.JacksonConfig;
import com.sentinelops.shared.exception.GlobalExceptionHandler;
import com.sentinelops.shared.observability.CorrelationIdFilter;
import com.sentinelops.shared.response.PagedResponse;
import com.sentinelops.shared.security.JwtTokenService;
import com.sentinelops.shared.security.RestAccessDeniedHandler;
import com.sentinelops.shared.security.RestAuthenticationEntryPoint;
import com.sentinelops.shared.security.SecurityConfig;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(
        controllers = {AuthController.class, UserController.class, AuditController.class},
        excludeAutoConfiguration = UserDetailsServiceAutoConfiguration.class)
@Import({
    SecurityConfig.class,
    JwtTokenService.class,
    RestAuthenticationEntryPoint.class,
    RestAccessDeniedHandler.class,
    GlobalExceptionHandler.class,
    JacksonConfig.class,
    CorrelationIdFilter.class
})
@ActiveProfiles("test")
class SecurityRbacWebMvcTest {

    @DynamicPropertySource
    static void dynamicJwtProps(DynamicPropertyRegistry registry) {
        byte[] bytes = new byte[48];
        new SecureRandom().nextBytes(bytes);
        String key = Base64.getEncoder().encodeToString(bytes);
        registry.add("sentinelops.security.jwt.secret", () -> key);
        registry.add("sentinelops.security.jwt.access-expiration-seconds", () -> "300");
        registry.add("sentinelops.security.jwt.refresh-expiration-seconds", () -> "3600");
        registry.add("sentinelops.security.jwt.issuer", () -> "sentinelops");
        registry.add("springdoc.swagger-ui.enabled", () -> "false");
        registry.add("springdoc.api-docs.enabled", () -> "false");
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtTokenService jwtTokenService;

    @MockBean
    private AuthService authService;

    @MockBean
    private UserService userService;

    @MockBean
    private AuditService auditService;

    @Test
    void unauthenticatedRequestsReturn401WithStandardizedEnvelope() throws Exception {
        mockMvc.perform(get("/api/v1/users/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value("AUTHENTICATION_REQUIRED"));

        mockMvc.perform(get("/api/v1/audit-logs"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value("AUTHENTICATION_REQUIRED"));
    }

    @Test
    void invalidBearerTokenReturns401() throws Exception {
        mockMvc.perform(get("/api/v1/users/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer invalid.jwt.value"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value("INVALID_TOKEN"));
    }

    @Test
    void nonAdminRolesAreForbiddenFromAdminAuditAndGovernanceEndpoints() throws Exception {
        List<RoleName> nonAdminRoles = List.of(
                RoleName.VIEWER,
                RoleName.SECURITY_ANALYST,
                RoleName.INCIDENT_RESPONDER,
                RoleName.SRE_ENGINEER);

        for (RoleName role : nonAdminRoles) {
            String token = jwtTokenService.generateAccessToken(10L, "user." + role.name().toLowerCase(), List.of(role.name()));

            mockMvc.perform(get("/api/v1/audit-logs")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.success").value(false))
                    .andExpect(jsonPath("$.error.code").value("ACCESS_DENIED"));

            mockMvc.perform(patch("/api/v1/users/5/roles")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"roles\":[\"VIEWER\"]}"))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error.code").value("ACCESS_DENIED"));

            mockMvc.perform(patch("/api/v1/users/5/status")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"status\":\"LOCKED\"}"))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error.code").value("ACCESS_DENIED"));
        }
    }

    @Test
    void adminCanAccessAuditLogsAndAllRolesCanAccessUsersMe() throws Exception {
        when(auditService.search(any(), any(), any(), any(), any(), any(), anyInt(), anyInt()))
                .thenReturn(new PagedResponse<>(List.of(), 0, 20, 0, 0, true));

        String adminToken = jwtTokenService.generateAccessToken(1L, "admin.user", List.of("ADMIN"));
        mockMvc.perform(get("/api/v1/audit-logs")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        for (RoleName role : RoleName.values()) {
            when(userService.getProfile(99L))
                    .thenReturn(new UserProfileResponse(
                            99L,
                            "op.user",
                            "op@sentinelops.local",
                            "Operator User",
                            UserStatus.ACTIVE,
                            List.of(role.name()),
                            Instant.now(),
                            null));

            String token = jwtTokenService.generateAccessToken(99L, "op.user", List.of(role.name()));
            mockMvc.perform(get("/api/v1/users/me")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.success").value(true))
                    .andExpect(jsonPath("$.data.roles[0]").value(role.name()));
        }
    }

    @Test
    void swaggerEndpointsAreNotPublicWhenDisabled() throws Exception {
        mockMvc.perform(get("/swagger-ui.html"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isUnauthorized());
    }
}
