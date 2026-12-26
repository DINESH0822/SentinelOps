package com.sentinelops.identity;

import java.time.Instant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Isolated transaction boundary for security-critical state updates (lockouts, revocations)
 * that must persist even when the calling authentication flow throws an exception.
 */
@Service
public class AuthSecurityStateService {

    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;

    public AuthSecurityStateService(
            UserRepository userRepository,
            RefreshTokenRepository refreshTokenRepository) {
        this.userRepository = userRepository;
        this.refreshTokenRepository = refreshTokenRepository;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public int revokeFamily(String tokenFamilyId, Instant revokedAt) {
        return refreshTokenRepository.revokeActiveTokensInFamily(tokenFamilyId, revokedAt);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void revokeExpiredToken(Long tokenId, Instant revokedAt) {
        refreshTokenRepository.findById(tokenId).ifPresent(token -> {
            if (token.getRevokedAt() == null) {
                token.setRevokedAt(revokedAt);
                refreshTokenRepository.save(token);
            }
        });
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean recordFailedLoginAttempt(Long userId, int maxFailedAttempts) {
        User user = userRepository.findById(userId).orElse(null);
        if (user == null) {
            return false;
        }
        int nextAttempts = user.getFailedLoginAttempts() + 1;
        user.setFailedLoginAttempts(nextAttempts);
        boolean newlyLocked = false;
        if (user.getStatus() == UserStatus.ACTIVE && maxFailedAttempts > 0 && nextAttempts >= maxFailedAttempts) {
            user.setStatus(UserStatus.LOCKED);
            newlyLocked = true;
        }
        userRepository.save(user);
        return newlyLocked;
    }
}
