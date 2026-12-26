package com.sentinelops.identity;

import com.sentinelops.audit.AuditOutcome;
import com.sentinelops.audit.AuditService;
import com.sentinelops.shared.exception.SentinelOpsException;
import com.sentinelops.shared.security.AuthenticatedUser;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Provides authenticated user profile lookup and ADMIN-only role/status administration.
 */
@Service
public class UserService {

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final AuditService auditService;
    private final TransactionTemplate transactionTemplate;

    public UserService(
            UserRepository userRepository,
            RoleRepository roleRepository,
            RefreshTokenRepository refreshTokenRepository,
            AuditService auditService,
            PlatformTransactionManager transactionManager) {
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.auditService = auditService;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    @Transactional(readOnly = true)
    public UserProfileResponse getProfile(Long userId) {
        User user = userRepository
                .findWithRolesById(userId)
                .orElseThrow(() -> new SentinelOpsException(
                        HttpStatus.NOT_FOUND,
                        "USER_NOT_FOUND",
                        "Authenticated user account was not found"));
        return UserProfileResponse.from(user);
    }

    public UserProfileResponse updateRoles(
            Long targetUserId,
            Set<RoleName> roleNames,
            AuthenticatedUser actor,
            String sourceIp) {
        RoleChangeResult result = transactionTemplate.execute(status -> {
            User target = userRepository
                    .findWithRolesById(targetUserId)
                    .orElseThrow(() -> new SentinelOpsException(
                            HttpStatus.NOT_FOUND,
                            "USER_NOT_FOUND",
                            "Target user account was not found"));

            Set<Role> resolvedRoles = new HashSet<>();
            for (RoleName roleName : roleNames) {
                Role role = roleRepository
                        .findByName(roleName)
                        .orElseThrow(() -> new SentinelOpsException(
                                HttpStatus.BAD_REQUEST,
                                "INVALID_ROLE",
                                "Requested role does not exist"));
                resolvedRoles.add(role);
            }

            List<String> previousRoles = target.getRoles().stream()
                    .map(r -> r.getName().name())
                    .sorted()
                    .toList();
            target.replaceRoles(resolvedRoles);
            User saved = userRepository.saveAndFlush(target);
            List<String> updatedRoles = saved.getRoles().stream()
                    .map(r -> r.getName().name())
                    .sorted()
                    .toList();

            return new RoleChangeResult(UserProfileResponse.from(saved), previousRoles, updatedRoles);
        });

        auditService.recordEvent(
                actor.userId(),
                actor.username(),
                "USER_ROLES_UPDATED",
                "USER",
                result.profile().id().toString(),
                AuditOutcome.SUCCESS,
                sourceIp,
                Map.of(
                        "targetUsername", result.profile().username(),
                        "previousRoles", result.previousRoles(),
                        "updatedRoles", result.updatedRoles()));

        return result.profile();
    }

    public UserProfileResponse updateStatus(
            Long targetUserId,
            UserStatus newStatus,
            AuthenticatedUser actor,
            String sourceIp) {
        StatusChangeResult result = transactionTemplate.execute(status -> {
            User target = userRepository
                    .findWithRolesById(targetUserId)
                    .orElseThrow(() -> new SentinelOpsException(
                            HttpStatus.NOT_FOUND,
                            "USER_NOT_FOUND",
                            "Target user account was not found"));

            UserStatus previousStatus = target.getStatus();
            target.setStatus(newStatus);
            if (newStatus == UserStatus.ACTIVE) {
                target.setFailedLoginAttempts(0);
            }
            User saved = userRepository.saveAndFlush(target);

            int revokedTokens = 0;
            if (newStatus != UserStatus.ACTIVE) {
                revokedTokens = refreshTokenRepository.revokeAllActiveTokensForUser(saved.getId(), Instant.now());
            }

            return new StatusChangeResult(UserProfileResponse.from(saved), previousStatus, revokedTokens);
        });

        auditService.recordEvent(
                actor.userId(),
                actor.username(),
                "USER_STATUS_UPDATED",
                "USER",
                result.profile().id().toString(),
                AuditOutcome.SUCCESS,
                sourceIp,
                Map.of(
                        "targetUsername", result.profile().username(),
                        "previousStatus", result.previousStatus().name(),
                        "updatedStatus", newStatus.name(),
                        "revokedTokens", result.revokedTokens()));

        return result.profile();
    }

    private record RoleChangeResult(
            UserProfileResponse profile,
            List<String> previousRoles,
            List<String> updatedRoles) {}

    private record StatusChangeResult(
            UserProfileResponse profile,
            UserStatus previousStatus,
            int revokedTokens) {}
}
