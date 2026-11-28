package com.ishan.security.jwt_auth_service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.OffsetDateTime;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;

import com.ishan.security.jwt_auth_service.enums.UserRole;
import com.ishan.security.jwt_auth_service.exception.EmailAlreadyExistsException;
import com.ishan.security.jwt_auth_service.repository.ActivityJdbcRepository;
import com.ishan.security.jwt_auth_service.repository.EmailVerificationTokenRepository;
import com.ishan.security.jwt_auth_service.repository.EventJdbcRepository;
import com.ishan.security.jwt_auth_service.repository.ParticipantJdbcRepository;
import com.ishan.security.jwt_auth_service.repository.UserRepository;
import com.ishan.security.jwt_auth_service.service.AuthService;
import com.ishan.security.jwt_auth_service.service.EmailService;
import com.ishan.security.jwt_auth_service.service.LocalEmailService;

/** Checks the JPA and JDBC mappings using H2 in PostgreSQL compatibility mode. */
@SpringBootTest(properties = {
        "NEON_JDBC_URL=jdbc:h2:mem:neon-schema;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "NEON_DB_USERNAME=sa",
        "NEON_DB_PASSWORD=",
        "JWT_SECRET=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWYwMTIzNDU2Nzg5YWJjZGVmMDEyMzQ1Njc4OWFiY2RlZg==",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
        "spring.sql.init.mode=always",
        "spring.sql.init.schema-locations=file:db/auth-schema.sql,classpath:neon-event-fixture.sql"
})
@ActiveProfiles("neon")
class NeonSchemaCompatibilityTest {
    @Autowired AuthService authService;
    @Autowired UserRepository users;
    @Autowired EmailVerificationTokenRepository tokens;
    @Autowired PasswordEncoder encoder;
    @Autowired EmailService emailService;
    @Autowired Environment environment;
    @Autowired EventJdbcRepository events;
    @Autowired ParticipantJdbcRepository participants;
    @Autowired ActivityJdbcRepository activities;

    @Test
    void activitiesAreReadInScheduleOrderForTheirEvent() {
        long eventId = events.create("Schedule", null, null);
        long otherEventId = events.create("Other event", null, null);
        var start = OffsetDateTime.parse("2026-11-28T10:00:00+01:00");
        activities.create(eventId, "Closing", "Hall", start.plusHours(2), start.plusHours(3));
        activities.create(eventId, "Opening", "Hall", start, start.plusHours(1));
        activities.create(otherEventId, "Other", "Lobby", start, start.plusHours(1));

        var schedule = activities.findByEventId(eventId);
        assertThat(schedule).extracting(ActivityJdbcRepository.Activity::activityName)
                .containsExactly("Opening", "Closing");
        assertThat(schedule.getFirst().timeStart().toInstant()).isEqualTo(start.toInstant());
        assertThat(schedule.getFirst().timeEnd().toInstant()).isEqualTo(start.plusHours(1).toInstant());
    }

    @Test
    void eventAndParticipantRepositoriesUseTheExplicitSchema() {
        authService.registerUser("host@example.com", "Strong!Pass123", "Event Host");
        long userId = users.findByEmail("host@example.com").orElseThrow().getUserId();
        long eventId = events.create("Gather", null, null);

        participants.add(eventId, userId, ParticipantJdbcRepository.Role.Host);

        var event = new EventJdbcRepository.Event(eventId, "Gather", null, null);
        assertThat(events.findById(eventId)).contains(event);
        assertThat(events.findAll()).contains(event);
        assertThat(participants.findByEventId(eventId)).containsExactly(
                new ParticipantJdbcRepository.Participant(eventId, userId, ParticipantJdbcRepository.Role.Host));
    }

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
