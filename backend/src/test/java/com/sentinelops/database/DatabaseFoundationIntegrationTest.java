package com.sentinelops.database;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sentinelops.audit.AuditLog;
import com.sentinelops.audit.AuditLogRepository;
import com.sentinelops.audit.AuditOutcome;
import com.sentinelops.identity.RefreshToken;
import com.sentinelops.identity.RefreshTokenRepository;
import com.sentinelops.identity.Role;
import com.sentinelops.identity.RoleName;
import com.sentinelops.identity.RoleRepository;
import com.sentinelops.identity.User;
import com.sentinelops.identity.UserRepository;
import com.sentinelops.identity.UserStatus;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@ActiveProfiles("test")
class DatabaseFoundationIntegrationTest {

    @Autowired
    private Flyway flyway;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private RoleRepository roleRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private RefreshTokenRepository refreshTokenRepository;

    @Autowired
    private AuditLogRepository auditLogRepository;

    @Test
    void flywayV1AppliedAndOracleSchemaTablesExistInSentinelOpsApp() {
        assertThat(flyway.info().current()).isNotNull();
        assertThat(flyway.info().current().getVersion().getVersion()).isEqualTo("1");
        assertThat(flyway.info().pending()).isEmpty();
        flyway.validate();

        Integer successCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM \"flyway_schema_history\" WHERE \"version\" = '1' AND \"success\" = 1",
                Integer.class);
        assertThat(successCount).isEqualTo(1);

        List<String> tables = jdbcTemplate.queryForList(
                "SELECT TABLE_NAME FROM USER_TABLES ORDER BY TABLE_NAME",
                String.class);
        assertThat(tables).contains("ROLES", "USERS", "USER_ROLES", "REFRESH_TOKENS", "AUDIT_LOGS");

        List<RoleName> seededRoles = roleRepository.findAll().stream().map(Role::getName).toList();
        assertThat(seededRoles).containsExactlyInAnyOrder(
                RoleName.ADMIN,
                RoleName.SECURITY_ANALYST,
                RoleName.INCIDENT_RESPONDER,
                RoleName.SRE_ENGINEER,
                RoleName.VIEWER);
    }

    @Test
    @Transactional
    void persistsAndValidatesUserRoleRefreshTokenAndAuditLogEntities() {
        Role viewerRole = roleRepository.findByName(RoleName.VIEWER).orElseThrow();
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String username = "it_user_" + suffix;

        User user = new User(
                username,
                username + "@sentinelops.local",
                "$2a$10$syntheticPlaceholderHashValueNotARealSecret000000000000",
                "Integration Test Operator");
        user.addRole(viewerRole);
        user = userRepository.saveAndFlush(user);

        assertThat(user.getId()).isNotNull();
        assertThat(user.getStatus()).isEqualTo(UserStatus.ACTIVE);
        assertThat(user.getCreatedAt()).isNotNull();

        String familyId = UUID.randomUUID().toString();
        RefreshToken token = new RefreshToken(
                user,
                "sha256_synthetic_test_hash_" + suffix,
                familyId,
                Instant.now().plus(7, ChronoUnit.DAYS),
                "127.0.0.1",
                "JUnit-Test-Agent");
        token = refreshTokenRepository.saveAndFlush(token);
        assertThat(token.getId()).isNotNull();

        AuditLog audit = new AuditLog(
                Instant.now(),
                user.getId(),
                user.getUsername(),
                "SCHEMA_SMOKE_TEST",
                "USER",
                user.getId().toString(),
                AuditOutcome.SUCCESS,
                "it-corr-" + suffix,
                "127.0.0.1",
                "{\"phase\":\"1A\",\"verified\":true}");
        auditLogRepository.saveAndFlush(audit);

        entityManager.clear();

        User reloaded = userRepository.findByUsernameIgnoreCase(username).orElseThrow();
        assertThat(reloaded.getRoles()).extracting(Role::getName).containsExactly(RoleName.VIEWER);
        assertThat(refreshTokenRepository.findByTokenHash("sha256_synthetic_test_hash_" + suffix))
                .isPresent();
        assertThat(auditLogRepository.findByActionOrderByEventTimeDesc("SCHEMA_SMOKE_TEST", org.springframework.data.domain.PageRequest.of(0, 5)))
                .isNotEmpty();
    }

    @Test
    @Transactional
    void rejectsDuplicateUsernameViaOracleUniqueConstraint() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String username = "dup_user_" + suffix;

        User first = new User(
                username,
                username + "@sentinelops.local",
                "$2a$10$syntheticPlaceholderHashValueNotARealSecret000000000000",
                "First User");
        userRepository.saveAndFlush(first);

        User duplicate = new User(
                username,
                "other_" + username + "@sentinelops.local",
                "$2a$10$syntheticPlaceholderHashValueNotARealSecret000000000000",
                "Second User");

        assertThatThrownBy(() -> userRepository.saveAndFlush(duplicate))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
