package com.sentinelops.identity;

import com.sentinelops.audit.AuditOutcome;
import com.sentinelops.audit.AuditService;
import com.sentinelops.shared.exception.SentinelOpsException;
import com.sentinelops.shared.security.AuthSecurityProperties;
import com.sentinelops.shared.security.AuthenticatedUser;
import com.sentinelops.shared.security.JwtTokenService;
import com.sentinelops.shared.security.TokenHashUtil;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Handles registration, credential verification, JWT issuance, atomic refresh-token rotation, and logout.
 * Uses bounded TransactionTemplate units so connections and row locks are released before separate audit calls.
 */
@Service
public class AuthService {

    private static final String BEARER_TYPE = "Bearer";

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenService jwtTokenService;
    private final AuthSecurityProperties authProperties;
    private final AuthSecurityStateService securityStateService;
    private final AuditService auditService;
    private final TransactionTemplate transactionTemplate;
    private final String timingMitigationHash;

    public AuthService(
            UserRepository userRepository,
            RoleRepository roleRepository,
            RefreshTokenRepository refreshTokenRepository,
            PasswordEncoder passwordEncoder,
            JwtTokenService jwtTokenService,
            AuthSecurityProperties authProperties,
            AuthSecurityStateService securityStateService,
            AuditService auditService,
            PlatformTransactionManager transactionManager) {
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtTokenService = jwtTokenService;
        this.authProperties = authProperties;
        this.securityStateService = securityStateService;
        this.auditService = auditService;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.timingMitigationHash = passwordEncoder.encode(UUID.randomUUID().toString());
    }

    public UserProfileResponse register(RegisterRequest request, String sourceIp) {
        String normalizedUsername = request.username().trim().toLowerCase(Locale.ROOT);
        String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);
        String normalizedFullName = request.fullName().trim();

        UserProfileResponse created;
        try {
            created = transactionTemplate.execute(status -> {
                if (userRepository.existsByUsernameIgnoreCase(normalizedUsername)
                        || userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
                    return null;
                }
                Role viewerRole = roleRepository
                        .findByName(RoleName.VIEWER)
                        .orElseThrow(() -> new IllegalStateException("Required default role VIEWER is not seeded"));

                User user = new User(
                        normalizedUsername,
                        normalizedEmail,
                        passwordEncoder.encode(request.password()),
                        normalizedFullName);
                user.addRole(viewerRole);
                User saved = userRepository.saveAndFlush(user);
                return UserProfileResponse.from(saved);
            });
        } catch (DataIntegrityViolationException ex) {
            auditService.recordEvent(
                    null,
                    normalizedUsername,
                    "AUTH_REGISTER",
                    "USER",
                    null,
                    AuditOutcome.FAILURE,
                    sourceIp,
                    Map.of("reason", "duplicate_account_race"));
            throw new SentinelOpsException(
                    HttpStatus.CONFLICT,
                    "ACCOUNT_EXISTS",
                    "An account with the provided username or email already exists");
        }

        if (created == null) {
            auditService.recordEvent(
                    null,
                    normalizedUsername,
                    "AUTH_REGISTER",
                    "USER",
                    null,
                    AuditOutcome.FAILURE,
                    sourceIp,
                    Map.of("reason", "duplicate_account"));
            throw new SentinelOpsException(
                    HttpStatus.CONFLICT,
                    "ACCOUNT_EXISTS",
                    "An account with the provided username or email already exists");
        }

        auditService.recordEvent(
                created.id(),
                created.username(),
                "AUTH_REGISTER",
                "USER",
                created.id() != null ? created.id().toString() : null,
                AuditOutcome.SUCCESS,
                sourceIp,
                Map.of("assignedRole", RoleName.VIEWER.name()));
        return created;
    }

    public AuthTokenResponse login(LoginRequest request, String sourceIp, String userAgent) {
        String identifier = request.usernameOrEmail().trim().toLowerCase(Locale.ROOT);
        Instant now = Instant.now();

        LoginAttemptResult result = transactionTemplate.execute(status -> {
            User user = userRepository
                    .findWithRolesByUsernameIgnoreCase(identifier)
                    .or(() -> userRepository.findWithRolesByEmailIgnoreCase(identifier))
                    .orElse(null);

            if (user == null) {
                passwordEncoder.matches(request.password(), timingMitigationHash);
                return new LoginAttemptResult(LoginOutcome.UNKNOWN, null, identifier, null, null, null);
            }

            if (user.getStatus() != UserStatus.ACTIVE) {
                return new LoginAttemptResult(
                        LoginOutcome.INACTIVE,
                        user.getId(),
                        user.getUsername(),
                        user.getStatus().name(),
                        null,
                        null);
            }

            if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
                return new LoginAttemptResult(
                        LoginOutcome.BAD_PASSWORD,
                        user.getId(),
                        user.getUsername(),
                        null,
                        null,
                        null);
            }

            user.setFailedLoginAttempts(0);
            user.setLastLoginAt(now);
            userRepository.saveAndFlush(user);

            String familyId = UUID.randomUUID().toString();
            AuthTokenResponse tokens = persistTokenPair(user, familyId, now, sourceIp, userAgent);
            return new LoginAttemptResult(
                    LoginOutcome.SUCCESS,
                    user.getId(),
                    user.getUsername(),
                    null,
                    familyId,
                    tokens);
        });

        if (result == null || result.outcome() == LoginOutcome.UNKNOWN) {
            auditService.recordEvent(
                    null,
                    identifier,
                    "AUTH_LOGIN",
                    "SESSION",
                    null,
                    AuditOutcome.FAILURE,
                    sourceIp,
                    Map.of("reason", "invalid_credentials"));
            throw new SentinelOpsException(
                    HttpStatus.UNAUTHORIZED,
                    "AUTHENTICATION_FAILED",
                    "Invalid credentials");
        }

        if (result.outcome() == LoginOutcome.INACTIVE) {
            auditService.recordEvent(
                    result.userId(),
                    result.username(),
                    "AUTH_LOGIN",
                    "SESSION",
                    result.userId() != null ? result.userId().toString() : null,
                    AuditOutcome.DENIED,
                    sourceIp,
                    Map.of("reason", "account_inactive", "status", result.inactiveStatus()));
            throw new SentinelOpsException(
                    HttpStatus.UNAUTHORIZED,
                    "AUTHENTICATION_FAILED",
                    "Invalid credentials or account unavailable");
        }

        if (result.outcome() == LoginOutcome.BAD_PASSWORD) {
            boolean newlyLocked = securityStateService.recordFailedLoginAttempt(
                    result.userId(),
                    authProperties.getMaxFailedLoginAttempts());
            auditService.recordEvent(
                    result.userId(),
                    result.username(),
                    "AUTH_LOGIN",
                    "SESSION",
                    result.userId() != null ? result.userId().toString() : null,
                    AuditOutcome.FAILURE,
                    sourceIp,
                    Map.of("reason", "invalid_credentials", "accountLocked", newlyLocked));
            if (newlyLocked) {
                auditService.recordEvent(
                        result.userId(),
                        result.username(),
                        "USER_ACCOUNT_LOCKED",
                        "USER",
                        result.userId() != null ? result.userId().toString() : null,
                        AuditOutcome.SUCCESS,
                        sourceIp,
                        Map.of("reason", "max_failed_login_attempts"));
            }
            throw new SentinelOpsException(
                    HttpStatus.UNAUTHORIZED,
                    "AUTHENTICATION_FAILED",
                    "Invalid credentials");
        }

        auditService.recordEvent(
                result.userId(),
                result.username(),
                "AUTH_LOGIN",
                "SESSION",
                result.userId() != null ? result.userId().toString() : null,
                AuditOutcome.SUCCESS,
                sourceIp,
                Map.of("familyId", result.familyId()));
        return result.tokens();
    }

    public AuthTokenResponse refresh(RefreshTokenRequest request, String sourceIp, String userAgent) {
        String rawToken = request.refreshToken().trim();
        String tokenHash = TokenHashUtil.sha256Hex(rawToken);
        Instant now = Instant.now();

        RefreshAttemptResult result = transactionTemplate.execute(status -> {
            RefreshToken existing = refreshTokenRepository
                    .findByTokenHashForUpdate(tokenHash)
                    .orElse(null);

            if (existing == null) {
                return new RefreshAttemptResult(RefreshOutcome.UNKNOWN, null, null, null, null, null, null);
            }

            Long ownerId = existing.getUser().getId();
            String familyId = existing.getTokenFamilyId();

            if (existing.getRevokedAt() != null) {
                return new RefreshAttemptResult(
                        RefreshOutcome.REUSED,
                        ownerId,
                        null,
                        familyId,
                        existing.getId(),
                        null,
                        null);
            }

            if (!existing.getExpiresAt().isAfter(now)) {
                existing.setRevokedAt(now);
                refreshTokenRepository.saveAndFlush(existing);
                return new RefreshAttemptResult(
                        RefreshOutcome.EXPIRED,
                        ownerId,
                        null,
                        familyId,
                        existing.getId(),
                        null,
                        null);
            }

            User user = userRepository.findWithRolesById(ownerId).orElse(null);
            if (user == null || user.getStatus() != UserStatus.ACTIVE) {
                return new RefreshAttemptResult(
                        RefreshOutcome.INACTIVE_USER,
                        ownerId,
                        user != null ? user.getUsername() : null,
                        familyId,
                        existing.getId(),
                        null,
                        null);
            }

            String nextRawRefresh = TokenHashUtil.generateOpaqueToken();
            RefreshToken replacement = new RefreshToken(
                    user,
                    TokenHashUtil.sha256Hex(nextRawRefresh),
                    familyId,
                    now.plusSeconds(jwtTokenService.getRefreshExpirationSeconds()),
                    sourceIp,
                    userAgent);
            replacement = refreshTokenRepository.saveAndFlush(replacement);

            existing.setRevokedAt(now);
            existing.setReplacedByTokenId(replacement.getId());
            refreshTokenRepository.saveAndFlush(existing);

            List<String> roleNames = extractSortedRoles(user);
            String accessToken = jwtTokenService.generateAccessToken(user.getId(), user.getUsername(), roleNames);
            AuthTokenResponse tokens = new AuthTokenResponse(
                    BEARER_TYPE,
                    accessToken,
                    jwtTokenService.getAccessExpirationSeconds(),
                    nextRawRefresh,
                    jwtTokenService.getRefreshExpirationSeconds(),
                    UserProfileResponse.from(user));

            return new RefreshAttemptResult(
                    RefreshOutcome.ROTATED,
                    user.getId(),
                    user.getUsername(),
                    familyId,
                    existing.getId(),
                    replacement.getId(),
                    tokens);
        });

        if (result == null || result.outcome() == RefreshOutcome.UNKNOWN) {
            auditService.recordEvent(
                    null,
                    null,
                    "AUTH_TOKEN_REFRESH",
                    "REFRESH_TOKEN",
                    null,
                    AuditOutcome.FAILURE,
                    sourceIp,
                    Map.of("reason", "unknown_token"));
            throw new SentinelOpsException(
                    HttpStatus.UNAUTHORIZED,
                    "INVALID_REFRESH_TOKEN",
                    "Refresh token is invalid or expired");
        }

        if (result.outcome() == RefreshOutcome.REUSED) {
            int revokedCount = securityStateService.revokeFamily(result.familyId(), now);
            auditService.recordEvent(
                    result.userId(),
                    null,
                    "AUTH_TOKEN_REUSE_DETECTED",
                    "REFRESH_TOKEN",
                    result.familyId(),
                    AuditOutcome.DENIED,
                    sourceIp,
                    Map.of(
                            "familyId", result.familyId(),
                            "reusedTokenId", result.sourceTokenId(),
                            "revokedFamilyTokens", revokedCount));
            throw new SentinelOpsException(
                    HttpStatus.UNAUTHORIZED,
                    "INVALID_REFRESH_TOKEN",
                    "Refresh token is invalid or expired");
        }

        if (result.outcome() == RefreshOutcome.EXPIRED) {
            auditService.recordEvent(
                    result.userId(),
                    null,
                    "AUTH_TOKEN_REFRESH",
                    "REFRESH_TOKEN",
                    result.sourceTokenId().toString(),
                    AuditOutcome.FAILURE,
                    sourceIp,
                    Map.of("reason", "expired_token", "familyId", result.familyId()));
            throw new SentinelOpsException(
                    HttpStatus.UNAUTHORIZED,
                    "INVALID_REFRESH_TOKEN",
                    "Refresh token is invalid or expired");
        }

        if (result.outcome() == RefreshOutcome.INACTIVE_USER) {
            securityStateService.revokeFamily(result.familyId(), now);
            auditService.recordEvent(
                    result.userId(),
                    result.username(),
                    "AUTH_TOKEN_REFRESH",
                    "REFRESH_TOKEN",
                    result.familyId(),
                    AuditOutcome.DENIED,
                    sourceIp,
                    Map.of("reason", "account_inactive", "familyId", result.familyId()));
            throw new SentinelOpsException(
                    HttpStatus.UNAUTHORIZED,
                    "AUTHENTICATION_FAILED",
                    "Invalid credentials or account unavailable");
        }

        auditService.recordEvent(
                result.userId(),
                result.username(),
                "AUTH_TOKEN_REFRESH",
                "REFRESH_TOKEN",
                result.issuedTokenId().toString(),
                AuditOutcome.SUCCESS,
                sourceIp,
                Map.of(
                        "familyId", result.familyId(),
                        "rotatedFromTokenId", result.sourceTokenId(),
                        "issuedTokenId", result.issuedTokenId()));
        return result.tokens();
    }

    public void logout(RefreshTokenRequest request, AuthenticatedUser actor, String sourceIp) {
        String rawToken = request.refreshToken().trim();
        String tokenHash = TokenHashUtil.sha256Hex(rawToken);
        Instant now = Instant.now();

        LogoutAttemptResult result = transactionTemplate.execute(status -> {
            RefreshToken existing = refreshTokenRepository
                    .findByTokenHashForUpdate(tokenHash)
                    .orElse(null);

            if (existing == null) {
                return new LogoutAttemptResult(LogoutOutcome.UNKNOWN, null, null, null, 0);
            }

            Long ownerId = existing.getUser().getId();
            String familyId = existing.getTokenFamilyId();

            if (actor != null && !ownerId.equals(actor.userId())) {
                return new LogoutAttemptResult(LogoutOutcome.OWNER_MISMATCH, ownerId, null, familyId, 0);
            }

            if (existing.getRevokedAt() != null || !existing.getExpiresAt().isAfter(now)) {
                return new LogoutAttemptResult(LogoutOutcome.ALREADY_INACTIVE, ownerId, null, familyId, 0);
            }

            int revoked = refreshTokenRepository.revokeActiveTokensInFamily(familyId, now);
            String ownerUsername = userRepository.findById(ownerId).map(User::getUsername).orElse(null);
            return new LogoutAttemptResult(LogoutOutcome.REVOKED, ownerId, ownerUsername, familyId, revoked);
        });

        if (result == null || result.outcome() == LogoutOutcome.UNKNOWN) {
            auditService.recordEvent(
                    actor != null ? actor.userId() : null,
                    actor != null ? actor.username() : null,
                    "AUTH_LOGOUT",
                    "REFRESH_TOKEN",
                    null,
                    AuditOutcome.FAILURE,
                    sourceIp,
                    Map.of("reason", "unknown_token"));
            throw new SentinelOpsException(
                    HttpStatus.UNAUTHORIZED,
                    "INVALID_REFRESH_TOKEN",
                    "Refresh token is invalid or expired");
        }

        if (result.outcome() == LogoutOutcome.OWNER_MISMATCH) {
            auditService.recordEvent(
                    actor.userId(),
                    actor.username(),
                    "AUTH_LOGOUT",
                    "REFRESH_TOKEN",
                    result.familyId(),
                    AuditOutcome.DENIED,
                    sourceIp,
                    Map.of("reason", "owner_mismatch", "familyId", result.familyId()));
            throw new SentinelOpsException(
                    HttpStatus.FORBIDDEN,
                    "ACCESS_DENIED",
                    "You do not have permission to revoke this token");
        }

        if (result.outcome() == LogoutOutcome.ALREADY_INACTIVE) {
            auditService.recordEvent(
                    result.ownerId(),
                    actor != null ? actor.username() : null,
                    "AUTH_LOGOUT",
                    "REFRESH_TOKEN",
                    result.familyId(),
                    AuditOutcome.FAILURE,
                    sourceIp,
                    Map.of("reason", "already_inactive", "familyId", result.familyId()));
            throw new SentinelOpsException(
                    HttpStatus.UNAUTHORIZED,
                    "INVALID_REFRESH_TOKEN",
                    "Refresh token is invalid or expired");
        }

        auditService.recordEvent(
                result.ownerId(),
                result.ownerUsername() != null ? result.ownerUsername() : (actor != null ? actor.username() : null),
                "AUTH_LOGOUT",
                "REFRESH_TOKEN",
                result.familyId(),
                AuditOutcome.SUCCESS,
                sourceIp,
                Map.of("familyId", result.familyId(), "revokedFamilyTokens", result.revokedCount()));
    }

    private AuthTokenResponse persistTokenPair(
            User user,
            String familyId,
            Instant now,
            String sourceIp,
            String userAgent) {
        String rawRefreshToken = TokenHashUtil.generateOpaqueToken();
        RefreshToken persistedRefresh = new RefreshToken(
                user,
                TokenHashUtil.sha256Hex(rawRefreshToken),
                familyId,
                now.plusSeconds(jwtTokenService.getRefreshExpirationSeconds()),
                sourceIp,
                userAgent);
        refreshTokenRepository.saveAndFlush(persistedRefresh);

        List<String> roleNames = extractSortedRoles(user);
        String accessToken = jwtTokenService.generateAccessToken(user.getId(), user.getUsername(), roleNames);
        return new AuthTokenResponse(
                BEARER_TYPE,
                accessToken,
                jwtTokenService.getAccessExpirationSeconds(),
                rawRefreshToken,
                jwtTokenService.getRefreshExpirationSeconds(),
                UserProfileResponse.from(user));
    }

    private static List<String> extractSortedRoles(User user) {
        return user.getRoles().stream()
                .map(role -> role.getName().name())
                .sorted()
                .toList();
    }

    private enum LoginOutcome {
        SUCCESS,
        UNKNOWN,
        INACTIVE,
        BAD_PASSWORD
    }

    private record LoginAttemptResult(
            LoginOutcome outcome,
            Long userId,
            String username,
            String inactiveStatus,
            String familyId,
            AuthTokenResponse tokens) {}

    private enum RefreshOutcome {
        ROTATED,
        UNKNOWN,
        REUSED,
        EXPIRED,
        INACTIVE_USER
    }

    private record RefreshAttemptResult(
            RefreshOutcome outcome,
            Long userId,
            String username,
            String familyId,
            Long sourceTokenId,
            Long issuedTokenId,
            AuthTokenResponse tokens) {}

    private enum LogoutOutcome {
        REVOKED,
        UNKNOWN,
        OWNER_MISMATCH,
        ALREADY_INACTIVE
    }

    private record LogoutAttemptResult(
            LogoutOutcome outcome,
            Long ownerId,
            String ownerUsername,
            String familyId,
            int revokedCount) {}
}
