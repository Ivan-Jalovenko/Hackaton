package com.ishan.security.jwt_auth_service.job;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.ishan.security.jwt_auth_service.repository.PasswordResetTokenRepository;
import com.ishan.security.jwt_auth_service.repository.RefreshTokenRepository;

import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Component
@RequiredArgsConstructor
@Slf4j
public class TokenCleanupJob {

    private final PasswordResetTokenRepository passwordResetTokenRepository;
    private final RefreshTokenRepository refreshTokenRepository;

    /**
     * Cleanup expired password reset tokens
     *
     * Runs every 1 hour
     */
    @Scheduled(cron = "0 0 * * * *")
    @Transactional
    public void cleanupPasswordResetTokens() {
        int count = passwordResetTokenRepository.deleteExpired();
        log.info("Password reset tokens cleaned up: {}", count);
    }

    @Scheduled(cron = "0 0 * * * *")
    @Transactional
    public void cleanupExpiredRefreshTokens() {
        // Keep unexpired revoked rows so replay detection can revoke their replacements.
        int count = refreshTokenRepository.deleteExpired();
        log.info("Expired refresh tokens cleaned up: {}", count);
    }
}
