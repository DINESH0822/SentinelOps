package com.sentinelops.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.sentinelops.audit.AuditOutcome;
import com.sentinelops.audit.AuditService;
import com.sentinelops.shared.exception.SentinelOpsException;
import com.sentinelops.shared.security.AuthSecurityProperties;
import com.sentinelops.shared.security.JwtProperties;
import com.sentinelops.shared.security.JwtTokenService;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

@ExtendWith(MockitoExtension.class)
class AuthServiceUnitTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private RoleRepository roleRepository;

    @Mock
    private RefreshTokenRepository refreshTokenRepository;

    @Mock
    private AuthSecurityStateService securityStateService;

    @Mock
    private AuditService auditService;

    @Mock
    private PlatformTransactionManager transactionManager;

    private PasswordEncoder passwordEncoder;
    private AuthService authService;

    @BeforeEach
    void setUp() {
        passwordEncoder = new BCryptPasswordEncoder();
        byte[] bytes = new byte[48];
        new SecureRandom().nextBytes(bytes);
        JwtProperties jwtProperties = new JwtProperties();
        jwtProperties.setSecret(Base64.getEncoder().encodeToString(bytes));
        jwtProperties.setAccessExpirationSeconds(900);
        jwtProperties.setRefreshExpirationSeconds(604800);
        jwtProperties.setIssuer("sentinelops");

        when(transactionManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());

        authService = new AuthService(
                userRepository,
                roleRepository,
                refreshTokenRepository,
                passwordEncoder,
                new JwtTokenService(jwtProperties),
                new AuthSecurityProperties(),
                securityStateService,
                auditService,
                transactionManager);
    }

    @Test
    void registerHashesPasswordWithBcryptAndAssignsViewerOnly() {
        String rawPassword = "UnitTest!" + UUID.randomUUID().toString().substring(0, 8);
        when(userRepository.existsByUsernameIgnoreCase("unit.op")).thenReturn(false);
        when(userRepository.existsByEmailIgnoreCase("unit.op@sentinelops.local")).thenReturn(false);
        when(roleRepository.findByName(RoleName.VIEWER))
                .thenReturn(Optional.of(new Role(RoleName.VIEWER, "Read-only observer")));
        when(userRepository.saveAndFlush(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            ReflectionTestUtils.setField(u, "id", 101L);
            return u;
        });

        UserProfileResponse response = authService.register(
                new RegisterRequest("UNIT.OP", "UNIT.OP@SentinelOps.Local", rawPassword, "Unit Operator"),
                "127.0.0.1");

        assertThat(response.username()).isEqualTo("unit.op");
        assertThat(response.email()).isEqualTo("unit.op@sentinelops.local");
        assertThat(response.roles()).containsExactly("VIEWER");

        verify(userRepository).saveAndFlush(argThat(saved ->
                !saved.getPasswordHash().equals(rawPassword)
                        && passwordEncoder.matches(rawPassword, saved.getPasswordHash())));
    }

    @Test
    void loginRejectsWrongPasswordWithGenericMessageAndRecordsFailureAudit() {
        String storedPassword = "Valid!" + UUID.randomUUID().toString().substring(0, 8);
        User user = new User(
                "unit.op",
                "unit.op@sentinelops.local",
                passwordEncoder.encode(storedPassword),
                "Unit Operator");
        ReflectionTestUtils.setField(user, "id", 102L);
        user.addRole(new Role(RoleName.VIEWER, "Read-only observer"));

        when(userRepository.findWithRolesByUsernameIgnoreCase("unit.op")).thenReturn(Optional.of(user));

        assertThatThrownBy(() -> authService.login(
                new LoginRequest("unit.op", "WrongPassword123"),
                "127.0.0.1",
                "JUnit"))
                .isInstanceOf(SentinelOpsException.class)
                .satisfies(ex -> {
                    SentinelOpsException sex = (SentinelOpsException) ex;
                    assertThat(sex.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED);
                    assertThat(sex.getMessage()).isEqualTo("Invalid credentials");
                });

        verify(auditService).recordEvent(
                any(),
                eq("unit.op"),
                eq("AUTH_LOGIN"),
                eq("SESSION"),
                any(),
                eq(AuditOutcome.FAILURE),
                eq("127.0.0.1"),
                argThat(details -> !String.valueOf(details).contains("WrongPassword123")));
    }
}
