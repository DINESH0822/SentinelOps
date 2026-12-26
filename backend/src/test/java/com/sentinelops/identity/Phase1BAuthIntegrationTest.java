package com.sentinelops.identity;

import static org.assertj.core.api.Assertions.assertThat;

import com.sentinelops.audit.AuditLog;
import com.sentinelops.audit.AuditLogRepository;
import com.sentinelops.shared.response.ApiResponse;
import com.sentinelops.shared.security.TokenHashUtil;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.web.client.RestTemplateCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(Phase1BAuthIntegrationTest.HttpClientConfig.class)
@ActiveProfiles("test")
class Phase1BAuthIntegrationTest {

    @TestConfiguration
    static class HttpClientConfig {
        @Bean
        RestTemplateCustomizer jdkClientHttpRequestFactoryCustomizer() {
            return restTemplate -> restTemplate.setRequestFactory(new JdkClientHttpRequestFactory());
        }
    }

    private final List<String> createdUsernames = new ArrayList<>();

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private RoleRepository roleRepository;

    @Autowired
    private RefreshTokenRepository refreshTokenRepository;

    @Autowired
    private AuditLogRepository auditLogRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @AfterEach
    void cleanupTestRecords() {
        for (String username : createdUsernames) {
            jdbcTemplate.update(
                    "DELETE FROM AUDIT_LOGS WHERE ACTOR_USERNAME = ? OR ACTOR_USER_ID IN (SELECT ID FROM USERS WHERE USERNAME = ?)",
                    username,
                    username);
            jdbcTemplate.update(
                    "DELETE FROM REFRESH_TOKENS WHERE USER_ID IN (SELECT ID FROM USERS WHERE USERNAME = ?)",
                    username);
            jdbcTemplate.update(
                    "DELETE FROM USER_ROLES WHERE USER_ID IN (SELECT ID FROM USERS WHERE USERNAME = ?)",
                    username);
            jdbcTemplate.update("DELETE FROM USERS WHERE USERNAME = ?", username);
        }
        createdUsernames.clear();
    }

    private String uniqueUsername(String prefix) {
        String name = (prefix + "_" + UUID.randomUUID().toString().substring(0, 8)).toLowerCase();
        createdUsernames.add(name);
        return name;
    }

    private static String syntheticPassword() {
        return "Sentinel!" + UUID.randomUUID().toString().substring(0, 8);
    }

    @Test
    void registersNormalizesAssignsViewerOnlyAndHashesPasswordWithBcrypt() {
        String rawUsername = uniqueUsername("reguser");
        String upperUsername = "  " + rawUsername.toUpperCase() + "  ";
        String email = "  " + rawUsername.toUpperCase() + "@SentinelOps.Local  ";
        String rawPassword = syntheticPassword();

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        // Attempt privilege escalation by sending extra roles field
        String payload = String.format(
                "{\"username\":\"%s\",\"email\":\"%s\",\"password\":\"%s\",\"fullName\":\"Viewer Operator\",\"roles\":[\"ADMIN\"]}",
                upperUsername,
                email,
                rawPassword);

        ResponseEntity<ApiResponse<UserProfileResponse>> regResp = restTemplate.exchange(
                "/api/v1/auth/register",
                HttpMethod.POST,
                new HttpEntity<>(payload, headers),
                new ParameterizedTypeReference<>() {});

        assertThat(regResp.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(regResp.getBody()).isNotNull();
        assertThat(regResp.getBody().success()).isTrue();
        UserProfileResponse profile = regResp.getBody().data();
        assertThat(profile.username()).isEqualTo(rawUsername);
        assertThat(profile.email()).isEqualTo(rawUsername + "@sentinelops.local");
        assertThat(profile.roles()).containsExactly("VIEWER");

        User persisted = userRepository.findWithRolesByUsernameIgnoreCase(rawUsername).orElseThrow();
        assertThat(persisted.getPasswordHash()).isNotEqualTo(rawPassword);
        assertThat(persisted.getPasswordHash()).startsWith("$2");
        assertThat(passwordEncoder.matches(rawPassword, persisted.getPasswordHash())).isTrue();

        // Duplicate username/email rejected with 409 Conflict
        ResponseEntity<ApiResponse<Object>> dupResp = restTemplate.exchange(
                "/api/v1/auth/register",
                HttpMethod.POST,
                new HttpEntity<>(payload, headers),
                new ParameterizedTypeReference<>() {});
        assertThat(dupResp.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    }

    @Test
    void loginIssuesJwtAndHashedRefreshTokenAndProtectsUsersMeStatelessly() {
        String username = uniqueUsername("loginuser");
        String password = syntheticPassword();
        registerViaApi(username, password);

        ResponseEntity<ApiResponse<AuthTokenResponse>> loginResp = loginViaApi(username, password);
        assertThat(loginResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(loginResp.getHeaders().get(HttpHeaders.SET_COOKIE)).isNull();

        AuthTokenResponse tokens = loginResp.getBody().data();
        assertThat(tokens.tokenType()).isEqualTo("Bearer");
        assertThat(tokens.accessToken()).isNotBlank();
        assertThat(tokens.refreshToken()).isNotBlank();

        // Raw refresh token must NOT be persisted in Oracle; only its SHA-256 hash
        assertThat(refreshTokenRepository.findByTokenHash(tokens.refreshToken())).isEmpty();
        assertThat(refreshTokenRepository.findByTokenHash(TokenHashUtil.sha256Hex(tokens.refreshToken()))).isPresent();

        // Authenticated /users/me succeeds
        HttpHeaders authHeaders = new HttpHeaders();
        authHeaders.setBearerAuth(tokens.accessToken());
        ResponseEntity<ApiResponse<UserProfileResponse>> meResp = restTemplate.exchange(
                "/api/v1/users/me",
                HttpMethod.GET,
                new HttpEntity<>(authHeaders),
                new ParameterizedTypeReference<>() {});
        assertThat(meResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(meResp.getBody().data().username()).isEqualTo(username);
        assertThat(meResp.getBody().data().roles()).containsExactly("VIEWER");

        // VIEWER denied from ADMIN audit-logs (403)
        ResponseEntity<ApiResponse<Object>> forbiddenResp = restTemplate.exchange(
                "/api/v1/audit-logs",
                HttpMethod.GET,
                new HttpEntity<>(authHeaders),
                new ParameterizedTypeReference<>() {});
        assertThat(forbiddenResp.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void invalidCredentialsLockAccountAndInactiveAccountsAreRejectedWithAuditRecord() {
        String username = uniqueUsername("lockuser");
        String password = syntheticPassword();
        registerViaApi(username, password);

        for (int attempt = 0; attempt < 5; attempt++) {
            ResponseEntity<ApiResponse<Object>> badLogin = restTemplate.exchange(
                    "/api/v1/auth/login",
                    HttpMethod.POST,
                    new HttpEntity<>(new LoginRequest(username, "WrongPass!" + attempt)),
                    new ParameterizedTypeReference<>() {});
            assertThat(badLogin.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        }

        User locked = userRepository.findByUsernameIgnoreCase(username).orElseThrow();
        assertThat(locked.getStatus()).isEqualTo(UserStatus.LOCKED);
        assertThat(locked.getFailedLoginAttempts()).isEqualTo(5);

        // Even valid password must now be rejected because account is LOCKED
        ResponseEntity<ApiResponse<AuthTokenResponse>> rejectedLogin = loginViaApi(username, password);
        assertThat(rejectedLogin.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

        // Disabled account must also be rejected
        locked.setStatus(UserStatus.DISABLED);
        userRepository.saveAndFlush(locked);
        ResponseEntity<ApiResponse<AuthTokenResponse>> disabledLogin = loginViaApi(username, password);
        assertThat(disabledLogin.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

        // Verify failure & lock audit events persisted with zero secret values
        List<AuditLog> audits = auditLogRepository.findAll().stream()
                .filter(a -> username.equals(a.getActorUsername()))
                .toList();
        assertThat(audits).anyMatch(a -> "AUTH_LOGIN".equals(a.getAction()));
        assertThat(audits).anyMatch(a -> "USER_ACCOUNT_LOCKED".equals(a.getAction()));
        assertThat(audits)
                .allSatisfy(a -> assertThat(String.valueOf(a.getDetailsJson())).doesNotContain(password));
    }

    @Test
    void refreshRotationReuseDetectionRevokesFamilyAndLogoutRevokesSession() {
        String username = uniqueUsername("rotuser");
        String password = syntheticPassword();
        registerViaApi(username, password);

        AuthTokenResponse initial = loginViaApi(username, password).getBody().data();
        String firstRefresh = initial.refreshToken();

        // 1. Rotate refresh token
        ResponseEntity<ApiResponse<AuthTokenResponse>> rotatedResp = restTemplate.exchange(
                "/api/v1/auth/refresh",
                HttpMethod.POST,
                new HttpEntity<>(new RefreshTokenRequest(firstRefresh)),
                new ParameterizedTypeReference<>() {});
        assertThat(rotatedResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        String secondRefresh = rotatedResp.getBody().data().refreshToken();
        assertThat(secondRefresh).isNotEqualTo(firstRefresh);

        // 2. Reusing old firstRefresh fails AND revokes the entire token family (including secondRefresh!)
        ResponseEntity<ApiResponse<Object>> reuseResp = restTemplate.exchange(
                "/api/v1/auth/refresh",
                HttpMethod.POST,
                new HttpEntity<>(new RefreshTokenRequest(firstRefresh)),
                new ParameterizedTypeReference<>() {});
        assertThat(reuseResp.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

        ResponseEntity<ApiResponse<Object>> postReuseSecondResp = restTemplate.exchange(
                "/api/v1/auth/refresh",
                HttpMethod.POST,
                new HttpEntity<>(new RefreshTokenRequest(secondRefresh)),
                new ParameterizedTypeReference<>() {});
        assertThat(postReuseSecondResp.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

        User user = userRepository.findByUsernameIgnoreCase(username).orElseThrow();
        List<AuditLog> reuseAudits = auditLogRepository.findAll().stream()
                .filter(a -> user.getId().equals(a.getActorUserId()) && "AUTH_TOKEN_REUSE_DETECTED".equals(a.getAction()))
                .toList();
        assertThat(reuseAudits).isNotEmpty();

        // 3. New login -> logout revokes session family
        AuthTokenResponse freshSession = loginViaApi(username, password).getBody().data();
        ResponseEntity<ApiResponse<Map<String, String>>> logoutResp = restTemplate.exchange(
                "/api/v1/auth/logout",
                HttpMethod.POST,
                new HttpEntity<>(new RefreshTokenRequest(freshSession.refreshToken())),
                new ParameterizedTypeReference<>() {});
        assertThat(logoutResp.getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<ApiResponse<Object>> postLogoutRefresh = restTemplate.exchange(
                "/api/v1/auth/refresh",
                HttpMethod.POST,
                new HttpEntity<>(new RefreshTokenRequest(freshSession.refreshToken())),
                new ParameterizedTypeReference<>() {});
        assertThat(postLogoutRefresh.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void concurrentRefreshRequestsAllowOnlySingleRotation() throws Exception {
        String username = uniqueUsername("concuser");
        String password = syntheticPassword();
        registerViaApi(username, password);
        String sharedRefresh = loginViaApi(username, password).getBody().data().refreshToken();

        int threads = 5;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch startGate = new CountDownLatch(1);
        List<Callable<HttpStatus>> tasks = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            tasks.add(() -> {
                startGate.await(5, TimeUnit.SECONDS);
                ResponseEntity<ApiResponse<AuthTokenResponse>> resp = restTemplate.exchange(
                        "/api/v1/auth/refresh",
                        HttpMethod.POST,
                        new HttpEntity<>(new RefreshTokenRequest(sharedRefresh)),
                        new ParameterizedTypeReference<>() {});
                return HttpStatus.valueOf(resp.getStatusCode().value());
            });
        }

        List<Future<HttpStatus>> futures = new ArrayList<>();
        for (Callable<HttpStatus> task : tasks) {
            futures.add(pool.submit(task));
        }
        startGate.countDown();

        int successCount = 0;
        int unauthorizedCount = 0;
        for (Future<HttpStatus> f : futures) {
            HttpStatus status = f.get(15, TimeUnit.SECONDS);
            if (status == HttpStatus.OK) {
                successCount++;
            } else if (status == HttpStatus.UNAUTHORIZED) {
                unauthorizedCount++;
            }
        }
        pool.shutdownNow();

        assertThat(successCount).isEqualTo(1);
        assertThat(unauthorizedCount).isEqualTo(threads - 1);
    }

    @Test
    void adminCanAssignRolesAndQueryAuditLogsWithoutExposingSecrets() {
        String adminUsername = uniqueUsername("adminop");
        String adminPassword = syntheticPassword();
        registerViaApi(adminUsername, adminPassword);

        // Elevate test admin user directly in repository fixture
        User adminUser = userRepository.findWithRolesByUsernameIgnoreCase(adminUsername).orElseThrow();
        Role adminRole = roleRepository.findByName(RoleName.ADMIN).orElseThrow();
        adminUser.replaceRoles(Set.of(adminRole));
        userRepository.saveAndFlush(adminUser);

        String targetUsername = uniqueUsername("analystop");
        String targetPassword = syntheticPassword();
        UserProfileResponse targetProfile = registerViaApi(targetUsername, targetPassword).getBody().data();

        AuthTokenResponse adminTokens = loginViaApi(adminUsername, adminPassword).getBody().data();
        HttpHeaders adminHeaders = new HttpHeaders();
        adminHeaders.setBearerAuth(adminTokens.accessToken());

        ResponseEntity<ApiResponse<UserProfileResponse>> assignResp = restTemplate.exchange(
                "/api/v1/users/" + targetProfile.id() + "/roles",
                HttpMethod.PATCH,
                new HttpEntity<>(new UpdateUserRolesRequest(Set.of(RoleName.SECURITY_ANALYST)), adminHeaders),
                new ParameterizedTypeReference<>() {});

        assertThat(assignResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(assignResp.getBody().data().roles()).containsExactly("SECURITY_ANALYST");

        ResponseEntity<ApiResponse<Map<String, Object>>> auditResp = restTemplate.exchange(
                "/api/v1/audit-logs?action=USER_ROLES_UPDATED&page=0&size=10",
                HttpMethod.GET,
                new HttpEntity<>(adminHeaders),
                new ParameterizedTypeReference<>() {});
        assertThat(auditResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(auditResp.getBody().success()).isTrue();

        List<AuditLog> allTargetAudits = auditLogRepository.findAll().stream()
                .filter(a -> adminUsername.equals(a.getActorUsername()) || targetUsername.equals(a.getActorUsername()))
                .toList();
        assertThat(allTargetAudits).isNotEmpty();
        assertThat(allTargetAudits).allSatisfy(entry -> {
            String details = String.valueOf(entry.getDetailsJson());
            assertThat(details).doesNotContain(adminPassword);
            assertThat(details).doesNotContain(targetPassword);
            assertThat(details).doesNotContain(adminTokens.accessToken());
            assertThat(details).doesNotContain(adminTokens.refreshToken());
        });
    }

    private ResponseEntity<ApiResponse<UserProfileResponse>> registerViaApi(String username, String password) {
        return restTemplate.exchange(
                "/api/v1/auth/register",
                HttpMethod.POST,
                new HttpEntity<>(new RegisterRequest(username, username + "@sentinelops.local", password, "Test Operator")),
                new ParameterizedTypeReference<>() {});
    }

    private ResponseEntity<ApiResponse<AuthTokenResponse>> loginViaApi(String usernameOrEmail, String password) {
        return restTemplate.exchange(
                "/api/v1/auth/login",
                HttpMethod.POST,
                new HttpEntity<>(new LoginRequest(usernameOrEmail, password)),
                new ParameterizedTypeReference<>() {});
    }
}
