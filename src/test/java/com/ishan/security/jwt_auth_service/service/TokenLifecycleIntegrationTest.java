package com.ishan.security.jwt_auth_service.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import com.ishan.security.jwt_auth_service.exception.InvalidRefreshTokenException;
import com.ishan.security.jwt_auth_service.exception.EmailAlreadyExistsException;
import com.ishan.security.jwt_auth_service.exception.EmailSendingException;
import com.ishan.security.jwt_auth_service.enums.UserRole;
import com.ishan.security.jwt_auth_service.model.EmailVerificationToken;
import com.ishan.security.jwt_auth_service.model.PasswordResetToken;
import com.ishan.security.jwt_auth_service.model.RefreshToken;
import com.ishan.security.jwt_auth_service.model.User;
import com.ishan.security.jwt_auth_service.repository.EmailVerificationTokenRepository;
import com.ishan.security.jwt_auth_service.repository.PasswordResetTokenRepository;
import com.ishan.security.jwt_auth_service.repository.RefreshTokenRepository;
import com.ishan.security.jwt_auth_service.repository.UserRepository;
import com.ishan.security.jwt_auth_service.util.EmailNormalizer;
import com.ishan.security.jwt_auth_service.util.TokenHashUtil;
import com.ishan.security.jwt_auth_service.util.UserMapper;

@DataJpaTest(showSql = false)
@ActiveProfiles("test")
@Import({AuthService.class, EmailVerificationService.class, PasswordResetService.class,
        EmailNormalizer.class, UserMapper.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class TokenLifecycleIntegrationTest {

    @Autowired private AuthService authService;
    @Autowired private PasswordResetService passwordResetService;
    @Autowired private UserRepository users;
    @Autowired private RefreshTokenRepository refreshTokens;
    @Autowired private PasswordResetTokenRepository resetTokens;
    @Autowired private EmailVerificationTokenRepository verificationTokens;
    @Autowired private PlatformTransactionManager transactionManager;

    @MockitoBean private JwtService jwtService;
    @MockitoBean private EmailService emailService;
    @MockitoBean private PasswordEncoder passwordEncoder;
    @MockitoBean private AuthenticationManager authenticationManager;

    private TransactionTemplate transaction;
    private User user;

    @BeforeEach
    void setUp() {
        transaction = new TransactionTemplate(transactionManager);
        transaction.executeWithoutResult(status -> {
            refreshTokens.deleteAll();
            resetTokens.deleteAll();
            verificationTokens.deleteAll();
            users.deleteAll();
        });
        user = users.saveAndFlush(User.builder()
                .email("user@example.com").name("Test User").password("encoded")
                .verified(true).createdAt(LocalDateTime.now()).build());
    }

    @Test
    void registrationPersistsNormalizedAccountAndHashedVerificationTokenAndRejectsDuplicate() {
        when(passwordEncoder.encode("valid-password")).thenReturn("encoded-new-password");

        var response = authService.registerUser(" NEW@example.com ", "valid-password", "New User");

        assertThat(response.getEmail()).isEqualTo("new@example.com");
        assertThat(response.getName()).isEqualTo("New User");
        User registered = users.findByEmail("new@example.com").orElseThrow();
        assertThat(registered.getPassword()).isEqualTo("encoded-new-password");
        assertThat(registered.getRole()).isEqualTo(UserRole.ROLE_USER);
        assertThat(registered.isVerified()).isFalse();
        assertThat(registered.getCreatedAt()).isNotNull();
        assertThat(registered.getLastVerificationEmailSent()).isNotNull();
        ArgumentCaptor<String> url = ArgumentCaptor.forClass(String.class);
        verify(emailService).sendVerificationEmail(eq("new@example.com"), eq("New User"), url.capture());
        String rawToken = url.getValue().substring(url.getValue().indexOf("token=") + 6);
        var verification = verificationTokens.findByUserUserId(registered.getUserId()).orElseThrow();
        assertThat(verification.getToken()).isEqualTo(TokenHashUtil.sha256Hex(rawToken)).isNotEqualTo(rawToken);
        assertThat(verification.isUsed()).isFalse();
        assertThat(verification.getExpiresAt()).isAfter(LocalDateTime.now());

        assertThatThrownBy(() -> authService.registerUser("New@EXAMPLE.com", "other-password", "Other Name"))
                .isInstanceOf(EmailAlreadyExistsException.class);
        assertThat(users.count()).isEqualTo(2);
        assertThat(verificationTokens.count()).isEqualTo(1);
    }

    @Test
    void registrationRollsBackAccountAndVerificationTokenWhenSendingEmailFails() {
        when(passwordEncoder.encode("valid-password")).thenReturn("encoded-new-password");
        doThrow(new EmailSendingException("Test delivery failure")).when(emailService)
                .sendVerificationEmail(eq("new@example.com"), eq("New User"), any());

        assertThatThrownBy(() -> authService.registerUser("NEW@example.com", "valid-password", "New User"))
                .isInstanceOf(EmailSendingException.class);

        assertThat(users.findByEmail("new@example.com")).isEmpty();
        assertThat(users.count()).isEqualTo(1);
        assertThat(verificationTokens.count()).isZero();
    }

    @Test
    void replayRevocationSurvivesExceptionAndCommit() {
        saveRefreshToken("used-jti", "used-token", true);
        saveRefreshToken("active-jti", "active-token", false);
        when(jwtService.extractJti("used-token")).thenReturn("used-jti");

        assertThatThrownBy(() -> authService.getRefreshAccessToken("used-token"))
                .isInstanceOf(InvalidRefreshTokenException.class);

        assertThat(refreshTokens.findByJti("active-jti").orElseThrow().isRevoked()).isTrue();
    }

    @Test
    void rotationConsumesOldTokenAndReplayRevokesReplacement() {
        saveRefreshToken("old-jti", "old-token", false);
        when(jwtService.extractJti("old-token")).thenReturn("old-jti");
        when(jwtService.validateRefreshToken(eq("old-token"), any())).thenReturn(true);
        when(jwtService.generateRefreshToken(any())).thenReturn("new-token");
        when(jwtService.extractJti("new-token")).thenReturn("new-jti");
        when(jwtService.generateAccessToken(any())).thenReturn("new-access");

        assertThat(authService.getRefreshAccessToken("old-token").getRefreshToken()).isEqualTo("new-token");
        assertThat(refreshTokens.findByJti("old-jti").orElseThrow().isRevoked()).isTrue();

        assertThatThrownBy(() -> authService.getRefreshAccessToken("old-token"))
                .isInstanceOf(InvalidRefreshTokenException.class);
        assertThat(refreshTokens.findByJti("new-jti").orElseThrow().isRevoked()).isTrue();
    }

    @Test
    void concurrentRefreshRequestsCannotBothRotateSameToken() throws Exception {
        saveRefreshToken("race-jti", "race-token", false);
        when(jwtService.extractJti("race-token")).thenReturn("race-jti");
        when(jwtService.validateRefreshToken(eq("race-token"), any())).thenReturn(true);
        when(jwtService.generateRefreshToken(any())).thenReturn("replacement-token");
        when(jwtService.extractJti("replacement-token")).thenReturn("replacement-jti");
        when(jwtService.generateAccessToken(any())).thenReturn("access-token");
        CountDownLatch start = new CountDownLatch(1);
        Callable<String> refresh = () -> {
            assertThat(start.await(10, TimeUnit.SECONDS)).isTrue();
            try {
                authService.getRefreshAccessToken("race-token");
                return "rotated";
            } catch (InvalidRefreshTokenException exception) {
                return "rejected";
            }
        };
        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(refresh);
            var second = executor.submit(refresh);
            start.countDown();
            assertThat(java.util.List.of(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder("rotated", "rejected");
        }
        assertThat(refreshTokens.findByJti("replacement-jti").orElseThrow().isRevoked()).isTrue();
    }

    @Test
    void resetTokenIsOneUseAndRevokesSessions() {
        resetTokens.saveAndFlush(PasswordResetToken.builder()
                .token(TokenHashUtil.sha256Hex("reset-token")).user(user)
                .expiresAt(LocalDateTime.now().plusMinutes(5)).createdAt(LocalDateTime.now()).build());
        saveRefreshToken("active-jti", "active-token", false);
        when(passwordEncoder.encode("new-password")).thenReturn("new-encoded");

        authService.resetPassword("reset-token", "new-password");

        assertThat(users.findById(user.getUserId()).orElseThrow().getPassword()).isEqualTo("new-encoded");
        assertThat(refreshTokens.findByJti("active-jti").orElseThrow().isRevoked()).isTrue();
        assertThatThrownBy(() -> authService.resetPassword("reset-token", "another-password"))
                .isInstanceOf(BadCredentialsException.class);
        assertThat(users.findById(user.getUserId()).orElseThrow().getPassword()).isEqualTo("new-encoded");
    }

    @Test
    void verificationResendReusesUniqueUserRowAndStoresOnlyHash() {
        transaction.executeWithoutResult(status -> {
            users.updateVerified(user.getUserId(), false);
            verificationTokens.saveAndFlush(EmailVerificationToken.builder()
                    .token(TokenHashUtil.sha256Hex("old-token")).user(user)
                    .expiresAt(LocalDateTime.now().plusMinutes(5)).createdAt(LocalDateTime.now()).build());
        });

        authService.resendEmail("USER@example.com");

        ArgumentCaptor<String> url = ArgumentCaptor.forClass(String.class);
        verify(emailService).sendVerificationEmail(eq(user.getEmail()), eq(user.getName()), url.capture());
        String rawToken = url.getValue().substring(url.getValue().indexOf("token=") + 6);
        assertThat(verificationTokens.count()).isEqualTo(1);
        assertThat(verificationTokens.findAll().getFirst().getToken())
                .isEqualTo(TokenHashUtil.sha256Hex(rawToken)).isNotEqualTo(rawToken);
        assertThatThrownBy(() -> authService.verifyEmail("old-token"))
                .isInstanceOf(BadCredentialsException.class);

        authService.verifyEmail(rawToken);
        assertThat(users.findById(user.getUserId()).orElseThrow().isVerified()).isTrue();
        assertThatThrownBy(() -> authService.verifyEmail(rawToken)).isInstanceOf(BadCredentialsException.class);
    }

    @Test
    void passwordResetCooldownIsSilentForKnownAndUnknownAccounts() {
        transaction.executeWithoutResult(status ->
                users.updateLastPasswordResetEmailSent(user.getUserId(), LocalDateTime.now()));

        passwordResetService.requestPasswordReset(user.getEmail());
        passwordResetService.requestPasswordReset("absent@example.com");

        verifyNoInteractions(emailService);
        assertThat(resetTokens.count()).isZero();
    }

    @Test
    void passwordResetEmailContainsRawTokenButDatabaseContainsOnlyHash() {
        passwordResetService.requestPasswordReset(user.getEmail());

        ArgumentCaptor<String> url = ArgumentCaptor.forClass(String.class);
        verify(emailService).sendPasswordResetEmail(eq(user.getEmail()), eq(user.getName()), url.capture());
        String rawToken = url.getValue().substring(url.getValue().indexOf("token=") + 6);
        assertThat(resetTokens.findAll().getFirst().getToken())
                .isEqualTo(TokenHashUtil.sha256Hex(rawToken)).isNotEqualTo(rawToken);
    }

    @Test
    void conditionalConsumeRejectsAlreadyUsedAndExpiredTokens() {
        resetTokens.saveAndFlush(PasswordResetToken.builder()
                .token("hash").user(user).expiresAt(LocalDateTime.now().plusMinutes(5))
                .createdAt(LocalDateTime.now()).build());
        transaction.executeWithoutResult(status -> {
            assertThat(resetTokens.consume("hash", LocalDateTime.now())).isEqualTo(1);
            assertThat(resetTokens.consume("hash", LocalDateTime.now())).isZero();
        });
        resetTokens.saveAndFlush(PasswordResetToken.builder()
                .token("expired").user(user).expiresAt(LocalDateTime.now().minusMinutes(1))
                .createdAt(LocalDateTime.now()).build());
        transaction.executeWithoutResult(status ->
                assertThat(resetTokens.consume("expired", LocalDateTime.now())).isZero());
    }

    @Test
    void refreshCleanupPreservesUnexpiredRevokedTokensForReplayDetection() {
        saveRefreshToken("active-jti", "active-token", false);
        saveRefreshToken("revoked-jti", "revoked-token", true);
        refreshTokens.saveAndFlush(RefreshToken.builder()
                .jti("expired-jti").tokenHash(TokenHashUtil.sha256Hex("expired-token")).user(user)
                .expiresAt(LocalDateTime.now().minusMinutes(1)).revoked(true)
                .createdAt(LocalDateTime.now().minusDays(8)).build());

        assertThat(refreshTokens.deleteExpired()).isEqualTo(1);

        assertThat(refreshTokens.findByJti("expired-jti")).isEmpty();
        assertThat(refreshTokens.findByJti("active-jti")).isPresent();
        assertThat(refreshTokens.findByJti("revoked-jti").orElseThrow().isRevoked()).isTrue();
    }

    private void saveRefreshToken(String jti, String rawToken, boolean revoked) {
        refreshTokens.saveAndFlush(RefreshToken.builder()
                .jti(jti).tokenHash(TokenHashUtil.sha256Hex(rawToken)).user(user)
                .expiresAt(LocalDateTime.now().plusMinutes(5)).revoked(revoked)
                .createdAt(LocalDateTime.now()).build());
    }
}
