package com.ishan.security.jwt_auth_service.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Base64;
import java.util.Date;

import javax.crypto.SecretKey;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.test.util.ReflectionTestUtils;

import com.ishan.security.jwt_auth_service.enums.UserRole;
import com.ishan.security.jwt_auth_service.model.User;
import com.ishan.security.jwt_auth_service.model.UserPrincipal;

import io.jsonwebtoken.JwtBuilder;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;

class JwtServiceTest {

    private final byte[] keyBytes = new byte[64];
    private final SecretKey signingKey = Keys.hmacShaKeyFor(keyBytes);
    private final JwtService service = new JwtService();
    private final UserDetails user = org.springframework.security.core.userdetails.User
            .withUsername("user@example.com").password("unused").roles("USER").build();

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(service, "secretKey", Base64.getEncoder().encodeToString(keyBytes));
        ReflectionTestUtils.setField(service, "accessTokenDurationMs", 900_000L);
        ReflectionTestUtils.setField(service, "refreshTokenDurationMs", 604_800_000L);
    }

    @Test
    void generatedTokensValidateOnlyForTheirIntendedUse() {
        String access = service.generateAccessToken(user);
        String refresh = service.generateRefreshToken(user);

        assertThat(service.validateAccessToken(access, user)).isTrue();
        assertThat(service.validateRefreshToken(refresh, user)).isTrue();
        assertThat(service.validateAccessToken(refresh, user)).isFalse();
        assertThat(service.validateRefreshToken(access, user)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = { "issuer", "expiration", "subject", "id" })
    void rejectsSignedTokensMissingRequiredClaims(String missingClaim) {
        JwtBuilder builder = validToken();
        switch (missingClaim) {
            case "issuer" -> builder.issuer(null);
            case "expiration" -> builder.expiration(null);
            case "subject" -> builder.subject(null);
            case "id" -> builder.id(null);
            default -> throw new IllegalArgumentException(missingClaim);
        }

        String token = builder.compact();
        assertThatThrownBy(() -> service.validateAccessToken(token, user)).isInstanceOf(JwtException.class);
    }

    @Test
    void rejectsForeignIssuerEvenWithSameSigningKey() {
        String token = validToken().issuer("other-service").compact();
        assertThatThrownBy(() -> service.extractUsername(token)).isInstanceOf(JwtException.class);
    }

    @Test
    void rejectsExpiredTokens() {
        String token = validToken().expiration(new Date(System.currentTimeMillis() - 60_000)).compact();
        assertThatThrownBy(() -> service.validateAccessToken(token, user)).isInstanceOf(JwtException.class);
    }

    @Test
    void rejectsIncorrectSignature() {
        SecretKey otherKey = Jwts.SIG.HS512.key().build();
        String token = validToken().signWith(otherKey).compact();
        assertThatThrownBy(() -> service.validateAccessToken(token, user)).isInstanceOf(JwtException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = { "disabled", "locked", "expired", "credentialsExpired" })
    void rejectsUnusableAccounts(String state) {
        UserDetails unavailableUser = org.springframework.security.core.userdetails.User
                .withUsername(user.getUsername()).password("unused").roles("USER")
                .disabled(state.equals("disabled"))
                .accountLocked(state.equals("locked"))
                .accountExpired(state.equals("expired"))
                .credentialsExpired(state.equals("credentialsExpired"))
                .build();

        assertThat(service.validateAccessToken(service.generateAccessToken(user), unavailableUser)).isFalse();
        assertThat(service.validateRefreshToken(service.generateRefreshToken(user), unavailableUser)).isFalse();
    }

    @Test
    void rejectsTokensForUnverifiedUsers() {
        User account = User.builder().email(user.getUsername()).role(UserRole.ROLE_USER).verified(false).build();
        UserPrincipal principal = new UserPrincipal(account);

        assertThat(service.validateAccessToken(service.generateAccessToken(user), principal)).isFalse();
        assertThat(service.validateRefreshToken(service.generateRefreshToken(user), principal)).isFalse();
        account.setVerified(true);
        assertThat(service.validateAccessToken(service.generateAccessToken(user), principal)).isTrue();
    }

    private JwtBuilder validToken() {
        return Jwts.builder()
                .subject(user.getUsername())
                .issuer("jwt-auth-service")
                .id("test-token-id")
                .expiration(new Date(System.currentTimeMillis() + 60_000))
                .claim("token_type", "access")
                .signWith(signingKey);
    }
}
