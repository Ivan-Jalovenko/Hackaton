package com.ishan.security.jwt_auth_service.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.ishan.security.jwt_auth_service.model.User;
import com.ishan.security.jwt_auth_service.model.UserPrincipal;
import com.ishan.security.jwt_auth_service.repository.EmailVerificationTokenRepository;
import com.ishan.security.jwt_auth_service.repository.PasswordResetTokenRepository;
import com.ishan.security.jwt_auth_service.repository.RefreshTokenRepository;
import com.ishan.security.jwt_auth_service.repository.UserRepository;
import com.ishan.security.jwt_auth_service.util.EmailNormalizer;
import com.ishan.security.jwt_auth_service.util.UserMapper;

@ExtendWith(MockitoExtension.class)
class LoginPasswordResetLockTest {

    @Mock private UserRepository users;
    @Mock private PasswordEncoder passwordEncoder;
    @Mock private UserMapper mapper;
    @Mock private AuthenticationManager authenticationManager;
    @Mock private JwtService jwtService;
    @Mock private EmailVerificationService verificationService;
    @Mock private EmailVerificationTokenRepository verificationTokens;
    @Mock private EmailNormalizer emailNormalizer;
    @Mock private PasswordResetTokenRepository resetTokens;
    @Mock private RefreshTokenRepository refreshTokens;
    @InjectMocks private AuthService authService;

    @Test
    void passwordCheckAndSessionCreationRunInsidePasswordResetAccountLock() {
        User user = User.builder().userId(1L).email("user@example.com").name("User")
                .password("encoded").verified(true).build();
        UserPrincipal principal = new UserPrincipal(user);
        when(emailNormalizer.normalize("USER@example.com")).thenReturn("user@example.com");
        when(users.findByEmailForUpdate("user@example.com")).thenReturn(Optional.of(user));
        when(authenticationManager.authenticate(any())).thenReturn(
                UsernamePasswordAuthenticationToken.authenticated(principal, null, principal.getAuthorities()));
        when(jwtService.generateAccessToken(principal)).thenReturn("access-token");
        when(jwtService.generateRefreshToken(principal)).thenReturn("refresh-token");
        when(jwtService.extractJti("refresh-token")).thenReturn("jti");

        authService.verifyUser("USER@example.com", "password");

        // Moving authentication above this lock reopens the old-password/reset race.
        var order = inOrder(users, authenticationManager, refreshTokens);
        order.verify(users).findByEmailForUpdate("user@example.com");
        order.verify(authenticationManager).authenticate(any());
        order.verify(users).updateLastLogin(any(), any());
        order.verify(refreshTokens).save(any());
    }

    @Test
    void unknownAccountStillUsesAuthenticationProviderAndReturnsGenericCredentialsError() {
        when(emailNormalizer.normalize("absent@example.com")).thenReturn("absent@example.com");
        when(users.findByEmailForUpdate("absent@example.com")).thenReturn(Optional.empty());
        when(authenticationManager.authenticate(any())).thenThrow(new BadCredentialsException("Bad credentials"));

        assertThatThrownBy(() -> authService.verifyUser("absent@example.com", "password"))
                .isInstanceOf(BadCredentialsException.class).hasMessage("Bad credentials");

        var order = inOrder(users, authenticationManager);
        order.verify(users).findByEmailForUpdate("absent@example.com");
        order.verify(authenticationManager).authenticate(any());
    }
}
