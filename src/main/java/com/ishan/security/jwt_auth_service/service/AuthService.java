package com.ishan.security.jwt_auth_service.service;

import java.time.LocalDateTime;
import java.util.Objects;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import com.ishan.security.jwt_auth_service.dto.response.JwtTokensDTO;
import com.ishan.security.jwt_auth_service.dto.response.RegisterResponseDTO;
import com.ishan.security.jwt_auth_service.exception.EmailAlreadyExistsException;
import com.ishan.security.jwt_auth_service.exception.EmailNotVerifiedException;
import com.ishan.security.jwt_auth_service.exception.InvalidRefreshTokenException;
import com.ishan.security.jwt_auth_service.model.EmailVerificationToken;
import com.ishan.security.jwt_auth_service.model.PasswordResetToken;
import com.ishan.security.jwt_auth_service.model.RefreshToken;
import com.ishan.security.jwt_auth_service.model.User;
import com.ishan.security.jwt_auth_service.model.UserPrincipal;
import com.ishan.security.jwt_auth_service.repository.EmailVerificationTokenRepository;
import com.ishan.security.jwt_auth_service.repository.PasswordResetTokenRepository;
import com.ishan.security.jwt_auth_service.repository.RefreshTokenRepository;
import com.ishan.security.jwt_auth_service.repository.UserRepository;
import com.ishan.security.jwt_auth_service.util.EmailNormalizer;
import com.ishan.security.jwt_auth_service.util.TokenHashUtil;
import com.ishan.security.jwt_auth_service.util.UserMapper;
import org.hibernate.exception.ConstraintViolationException;

import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final UserMapper userMapper;
    private final AuthenticationManager authManager;
    private final JwtService jwtService;
    private final EmailVerificationService emailVerificationService;
    private final EmailVerificationTokenRepository emailVerificationTokenRepository;
    private final EmailNormalizer emailNormalizer;
    private final PasswordResetTokenRepository passwordResetTokenRepository;
    private final RefreshTokenRepository refreshTokenRepository;

    @Value("${app.security.resend-email-cooldown-minutes}")
    private int cooldownMinutes;

    @Value("${jwt.refresh.expiration}")
    private long refreshTokenDurationMs;

    @Transactional
    public RegisterResponseDTO registerUser(String email, String password, String name) {

        String normalizedEmail = emailNormalizer.normalize(email);

        if (userRepository.existsByEmail(normalizedEmail)) {
            throw new EmailAlreadyExistsException(email);
        }

        String encodedPassword = passwordEncoder.encode(password);
        User user = Objects.requireNonNull(userMapper.toEntity(name, encodedPassword, normalizedEmail));

        try {
            userRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException e) {
            if (isUniqueEmailViolation(e)) {
                throw new EmailAlreadyExistsException(user.getEmail());
            }
            throw e;
        }

        emailVerificationService.sendVerificationEmail(user);

        return new RegisterResponseDTO(user.getEmail(), user.getName());
    }

    @Transactional
    public JwtTokensDTO verifyUser(String email, String password) {
        String normalizedEmail = emailNormalizer.normalize(email);
        // Hold the same account lock as password reset before checking credentials.
        // Still authenticate unknown accounts so the provider keeps its timing defenses.
        var account = userRepository.findByEmailForUpdate(normalizedEmail);
        Authentication authentication = authManager.authenticate(
                new UsernamePasswordAuthenticationToken(
                        normalizedEmail,
                        password));

        UserPrincipal userPrincipal = (UserPrincipal) authentication.getPrincipal();
        User user = account.orElseThrow(() -> new BadCredentialsException("Invalid credentials"));

        if (!user.isVerified()) {
            throw new EmailNotVerifiedException();
        }

        userRepository.updateLastLogin(user.getUserId(), LocalDateTime.now());

        String accessToken = jwtService.generateAccessToken(userPrincipal);
        String refreshToken = jwtService.generateRefreshToken(userPrincipal);

        String jti = jwtService.extractJti(refreshToken);
        String tokenHash = TokenHashUtil.sha256Hex(refreshToken);

        refreshTokenRepository.save(
                RefreshToken.builder()
                        .jti(jti)
                        .tokenHash(tokenHash)
                        .user(user)
                        .expiresAt(LocalDateTime.now().plusSeconds(refreshTokenDurationMs / 1000))
                        .revoked(false)
                        .rotatedFromJti(null)
                        .createdAt(LocalDateTime.now())
                        .build());

        return new JwtTokensDTO(accessToken, refreshToken);
    }

    @Transactional
    public void verifyEmail(String token) {
        String tokenHash = TokenHashUtil.sha256Hex(token);
        EmailVerificationToken verificationToken = emailVerificationTokenRepository.findByToken(tokenHash)
                .orElseThrow(() -> new BadCredentialsException("Invalid token"));
        User user = userRepository.findByIdForUpdate(verificationToken.getUser().getUserId())
                .orElseThrow(() -> new BadCredentialsException("Invalid token"));
        if (emailVerificationTokenRepository.consume(tokenHash, LocalDateTime.now()) != 1) {
            throw new BadCredentialsException("Invalid or expired token");
        }
        userRepository.updateVerified(user.getUserId(), true);
    }

    @Transactional(dontRollbackOn = InvalidRefreshTokenException.class)
    public JwtTokensDTO getRefreshAccessToken(String refreshToken) {

        String jti = jwtService.extractJti(refreshToken);
        RefreshToken storedToken = refreshTokenRepository.findByJti(jti)
                .orElseThrow(() -> new InvalidRefreshTokenException("Invalid refresh token"));
        User user = userRepository.findByIdForUpdate(storedToken.getUser().getUserId())
                .orElseThrow(() -> new InvalidRefreshTokenException("Invalid refresh token"));

        if (storedToken.isRevoked()) {
            refreshTokenRepository.revokeAllByUserId(storedToken.getUser().getUserId());
            throw new InvalidRefreshTokenException("Refresh token has been revoked");
        }

        if (!storedToken.getExpiresAt().isAfter(LocalDateTime.now())) {
            throw new InvalidRefreshTokenException("Refresh token expired");
        }

        // Verify token hash matches stored hash
        String presentedHash = TokenHashUtil.sha256Hex(refreshToken);
        if (!presentedHash.equals(storedToken.getTokenHash())) {
            refreshTokenRepository.revokeAllByUserId(storedToken.getUser().getUserId());
            throw new InvalidRefreshTokenException("Invalid refresh token payload");
        }

        UserDetails userDetails = new UserPrincipal(user);

        // Validate JWT signature and claims
        if (!jwtService.validateRefreshToken(refreshToken, userDetails)) {
            throw new InvalidRefreshTokenException("Invalid or expired refresh token");
        }
        if (!user.isVerified()) {
            throw new InvalidRefreshTokenException("Account is not verified");
        }

        // Claim exactly once, including when two transactions read the old state.
        if (refreshTokenRepository.consume(jti, LocalDateTime.now()) != 1) {
            refreshTokenRepository.revokeAllByUserId(user.getUserId());
            throw new InvalidRefreshTokenException("Refresh token has already been used");
        }

        String newRefreshToken = jwtService.generateRefreshToken(userDetails);
        String newJti = jwtService.extractJti(newRefreshToken);
        String newHash = TokenHashUtil.sha256Hex(newRefreshToken);

        refreshTokenRepository.save(
                RefreshToken.builder()
                        .jti(newJti)
                        .tokenHash(newHash)
                        .user(user)
                        .expiresAt(LocalDateTime.now().plusSeconds(refreshTokenDurationMs / 1000))
                        .revoked(false)
                        .rotatedFromJti(jti)
                        .createdAt(LocalDateTime.now())
                        .build());

        String newAccessToken = jwtService.generateAccessToken(userDetails);

        return new JwtTokensDTO(newAccessToken, newRefreshToken);
    }

    @Transactional
    public void logout(String refreshToken) {
        String jti = jwtService.extractJti(refreshToken);
        refreshTokenRepository.findByJti(jti)
                .ifPresent(token -> {
                    userRepository.findByIdForUpdate(token.getUser().getUserId());
                    if (TokenHashUtil.sha256Hex(refreshToken).equals(token.getTokenHash())) {
                        refreshTokenRepository.revokeAllByUserId(token.getUser().getUserId());
                    }
                });
    }

    @Transactional
    public void resendEmail(String email) {

        String normalizedEmail = emailNormalizer.normalize(email);

        userRepository.findByEmailForUpdate(normalizedEmail).ifPresent(user -> {
            if (user.isVerified()) {
                // Do not reveal verification status
                return;
            }

            LocalDateTime lastSent = user.getLastVerificationEmailSent();
            if (lastSent != null && lastSent.isAfter(LocalDateTime.now().minusMinutes(cooldownMinutes))) {
                // Respect cooldown silently without throwing
                return;
            }

            emailVerificationService.sendVerificationEmail(user);
        });

        // Intentionally always return silently to avoid email enumeration
    }

    @Transactional
    public void resetPassword(String token, String newPassword) {

        String tokenHash = TokenHashUtil.sha256Hex(token);
        PasswordResetToken resetToken = passwordResetTokenRepository.findByToken(tokenHash)
                .orElseThrow(() -> new BadCredentialsException("Invalid token"));
        User user = userRepository.findByIdForUpdate(resetToken.getUser().getUserId())
                .orElseThrow(() -> new BadCredentialsException("Invalid token"));
        if (passwordResetTokenRepository.consume(tokenHash, LocalDateTime.now()) != 1) {
            throw new BadCredentialsException("Invalid or expired token");
        }

        // Update password
        userRepository.updatePassword(
                user.getUserId(),
                passwordEncoder.encode(newPassword));

        // Invalidate all other reset tokens
        passwordResetTokenRepository.invalidateAllForUser(user.getUserId());

        // Revoke all refresh tokens for the user to force re-authentication
        refreshTokenRepository.revokeAllByUserId(user.getUserId());
    }

    @Transactional
    public PasswordResetToken validateToken(String token) {
        PasswordResetToken resetToken = passwordResetTokenRepository
                .findByToken(TokenHashUtil.sha256Hex(token))
                .orElseThrow(() -> new BadCredentialsException("Invalid token"));

        if (resetToken.isUsed()) {
            throw new BadCredentialsException("Token already used");
        }

        if (!resetToken.getExpiresAt().isAfter(LocalDateTime.now())) {
            throw new BadCredentialsException("Token expired");
        }

        return resetToken;
    }

    private boolean isUniqueEmailViolation(DataIntegrityViolationException exception) {
        Throwable cause = exception;
        while (cause != null) {
            if (cause instanceof ConstraintViolationException violation) {
                return "23505".equals(violation.getSQLState());
            }
            cause = cause.getCause();
        }
        return false;
    }
}
