package com.ishan.security.jwt_auth_service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;

import com.ishan.security.jwt_auth_service.enums.UserRole;
import com.ishan.security.jwt_auth_service.exception.EmailAlreadyExistsException;
import com.ishan.security.jwt_auth_service.repository.EmailVerificationTokenRepository;
import com.ishan.security.jwt_auth_service.repository.UserRepository;
import com.ishan.security.jwt_auth_service.service.AuthService;
import com.ishan.security.jwt_auth_service.service.EmailService;
import com.ishan.security.jwt_auth_service.service.LocalEmailService;

/** Checks the hand-written SQL against JPA using H2, without contacting Neon. */
@SpringBootTest(properties = {
        "NEON_JDBC_URL=jdbc:h2:mem:neon-schema;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "NEON_DB_USERNAME=sa",
        "NEON_DB_PASSWORD=",
        "JWT_SECRET=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWYwMTIzNDU2Nzg5YWJjZGVmMDEyMzQ1Njc4OWFiY2RlZg==",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
        "spring.sql.init.mode=always",
        "spring.sql.init.schema-locations=file:db/auth-schema.sql"
})
@ActiveProfiles("neon")
class NeonSchemaCompatibilityTest {
    @Autowired AuthService authService;
    @Autowired UserRepository users;
    @Autowired EmailVerificationTokenRepository tokens;
    @Autowired PasswordEncoder encoder;
    @Autowired EmailService emailService;
    @Autowired Environment environment;

    @Test
    void explicitSchemaValidatesAndSupportsRegistrationWithoutSmtp() {
        assertThat(environment.getProperty("spring.jpa.hibernate.ddl-auto")).isEqualTo("validate");
        assertThat(emailService).isInstanceOf(LocalEmailService.class);
        authService.registerUser("NEON-TEST@example.com", "Strong!Pass123", "Neon Test");
        var user = users.findByEmail("neon-test@example.com").orElseThrow();
        assertThat(user.getRole()).isEqualTo(UserRole.ROLE_USER);
        assertThat(user.isVerified()).isFalse();
        assertThat(encoder.matches("Strong!Pass123", user.getPassword())).isTrue();
        assertThat(tokens.findByUserUserId(user.getUserId()).orElseThrow().getToken()).hasSize(64);
        assertThatThrownBy(() -> authService.registerUser("neon-test@example.com", "Other!Pass123", "Duplicate"))
                .isInstanceOf(EmailAlreadyExistsException.class);
    }
}
