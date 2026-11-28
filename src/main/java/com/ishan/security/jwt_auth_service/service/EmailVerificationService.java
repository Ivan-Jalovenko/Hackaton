package com.ishan.security.jwt_auth_service.service;

import java.time.LocalDateTime;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.ishan.security.jwt_auth_service.model.EmailVerificationToken;
import com.ishan.security.jwt_auth_service.model.User;
import com.ishan.security.jwt_auth_service.repository.EmailVerificationTokenRepository;
import com.ishan.security.jwt_auth_service.repository.UserRepository;
import com.ishan.security.jwt_auth_service.util.TokenHashUtil;

import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class EmailVerificationService {

    private final EmailService emailService;
    private final EmailVerificationTokenRepository emailVerificationTokenRepository;
    private final UserRepository userRepository;

    @Value("${app.backend-url}")
    private String backendUrl;

    @Value("${app.security.token.expiry-minutes}")
    private int expiryMinutes;

    @Transactional
    public void sendVerificationEmail(User user) {
        // Serialize resends for the account and reuse its unique token row.
        User lockedUser = userRepository.findByIdForUpdate(user.getUserId())
                .orElseThrow(() -> new IllegalStateException("Verification account no longer exists"));
        String token = UUID.randomUUID().toString();
        LocalDateTime now = LocalDateTime.now();
        EmailVerificationToken verificationToken = emailVerificationTokenRepository
                .findByUserUserId(lockedUser.getUserId())
                .orElseGet(() -> EmailVerificationToken.builder()
                        .user(lockedUser)
                        .createdAt(now)
                        .build());
        verificationToken.setToken(TokenHashUtil.sha256Hex(token));
        verificationToken.setExpiresAt(now.plusMinutes(expiryMinutes));
        verificationToken.setUsed(false);

        emailVerificationTokenRepository.save(verificationToken);
        String verificationUrl = backendUrl + "/api/v1/auth/verify-email?token=" + token;

        emailService.sendVerificationEmail(lockedUser.getEmail(), lockedUser.getName(), verificationUrl);
        userRepository.updateLastVerificationEmailSent(lockedUser.getUserId(), now);
    }
}
