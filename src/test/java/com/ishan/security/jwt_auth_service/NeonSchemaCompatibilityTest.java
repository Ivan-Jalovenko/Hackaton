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

import com.ishan.security.jwt_auth_service.dto.request.ActivityCreateDTO;
import com.ishan.security.jwt_auth_service.dto.request.EventCreateDTO;
import com.ishan.security.jwt_auth_service.dto.response.EventResponseDTO;
import com.ishan.security.jwt_auth_service.enums.UserRole;
import com.ishan.security.jwt_auth_service.exception.EmailAlreadyExistsException;
import com.ishan.security.jwt_auth_service.exception.EventAccessDeniedException;
import com.ishan.security.jwt_auth_service.exception.EventNotFoundException;
import com.ishan.security.jwt_auth_service.repository.ActivityJdbcRepository;
import com.ishan.security.jwt_auth_service.repository.EventJdbcRepository;
import com.ishan.security.jwt_auth_service.repository.ParticipantJdbcRepository;
import com.ishan.security.jwt_auth_service.repository.UserRepository;
import com.ishan.security.jwt_auth_service.service.AuthService;
import com.ishan.security.jwt_auth_service.service.EmailService;
import com.ishan.security.jwt_auth_service.service.EventService;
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
    @Autowired PasswordEncoder encoder;
    @Autowired EmailService emailService;
    @Autowired Environment environment;
    @Autowired EventJdbcRepository events;
    @Autowired ParticipantJdbcRepository participants;
    @Autowired ActivityJdbcRepository activities;

    @Autowired EventService eventService;

    @Test
    void creatingAnEventStoresTheEventFirstActivityAndCreatorAsHost() {
        authService.registerUser("creator@example.com", "Strong!Pass123", "Creator");
        long userId = users.findByEmail("creator@example.com").orElseThrow().getUserId();

        var created = eventService.createEvent(
                new EventCreateDTO("Neon Summit", "  Talks about Postgres  ", "Room 1", "2027-05-12", "09:30"),
                userId);

        assertThat(created.name()).isEqualTo("Neon Summit");
        assertThat(created.description()).isEqualTo("Talks about Postgres");
        assertThat(created.activities()).hasSize(1);
        assertThat(created.activities().getFirst().location()).isEqualTo("Room 1");
        assertThat(created.activities().getFirst().timeStart().toInstant())
                .isEqualTo(OffsetDateTime.parse("2027-05-12T09:30:00Z").toInstant());
        assertThat(created.owner()).isTrue();
        assertThat(created.people()).containsExactly(
                new EventResponseDTO.PersonResponseDTO("Creator", "Host"));
        assertThat(eventService.listEvents(null)).isEmpty();
        assertThat(eventService.listEvents(userId))
                .extracting(EventResponseDTO::id).containsExactly(created.id());
        assertThat(eventService.listEvents(userId))
                .filteredOn(event -> event.id() == created.id())
                .extracting(EventResponseDTO::owner).containsExactly(true);
    }

    @Test
    void everyAccountSeesOnlyTheEventsItCreated() {
        authService.registerUser("alice@example.com", "Strong!Pass123", "Alice");
        authService.registerUser("bob@example.com", "Strong!Pass123", "Bob");
        long aliceId = users.findByEmail("alice@example.com").orElseThrow().getUserId();
        long bobId = users.findByEmail("bob@example.com").orElseThrow().getUserId();

        assertThat(eventService.listEvents(aliceId)).isEmpty();
        assertThat(eventService.listEvents(bobId)).isEmpty();

        long aliceEventId = eventService.createEvent(
                new EventCreateDTO("Alice meetup", null, "Hall", "2027-05-12", "09:00"), aliceId).id();
        long bobEventId = eventService.createEvent(
                new EventCreateDTO("Bob meetup", null, "Hall", "2027-05-13", "10:00"), bobId).id();

        assertThat(eventService.listEvents(aliceId)).extracting(EventResponseDTO::id)
                .containsExactly(aliceEventId);
        assertThat(eventService.listEvents(bobId)).extracting(EventResponseDTO::id)
                .containsExactly(bobEventId);

        assertThatThrownBy(() -> eventService.findEvent(aliceEventId, bobId))
                .isInstanceOf(EventNotFoundException.class);
        assertThatThrownBy(() -> eventService.findEvent(aliceEventId, null))
                .isInstanceOf(EventNotFoundException.class);
    }

    @Test
    void onlyTheHostCanChangeOrRemoveAnEvent() {
        authService.registerUser("owner@example.com", "Strong!Pass123", "Owner");
        authService.registerUser("guest@example.com", "Strong!Pass123", "Guest");
        long ownerId = users.findByEmail("owner@example.com").orElseThrow().getUserId();
        long guestId = users.findByEmail("guest@example.com").orElseThrow().getUserId();
        long eventId = eventService.createEvent(
                new EventCreateDTO("Hosted", null, "Hall", "2027-05-12", "09:00"), ownerId).id();

        assertThatThrownBy(() -> eventService.deleteEvent(eventId, guestId))
                .isInstanceOf(EventAccessDeniedException.class);
        assertThat(events.findById(eventId)).isPresent();

        eventService.deleteEvent(eventId, ownerId);
        assertThat(events.findById(eventId)).isEmpty();
    }

    @Test
    void addingAnActivityFailsWhenTheEndIsNotAfterTheStart() {
        authService.registerUser("planner@example.com", "Strong!Pass123", "Planner");
        long userId = users.findByEmail("planner@example.com").orElseThrow().getUserId();
        long eventId = eventService.createEvent(
                new EventCreateDTO("Planned", null, "Hall", "2027-05-12", "09:00"), userId).id();

        assertThatThrownBy(() -> eventService.addActivity(eventId,
                new ActivityCreateDTO("Backwards", "Hall", "2027-05-12", "11:00", "10:00"), userId))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("after its start time");

        var updated = eventService.addActivity(eventId,
                new ActivityCreateDTO("Keynote", "Main hall", "2027-05-12", "10:00", null), userId);
        assertThat(updated.activities()).hasSize(2);
        assertThat(updated.activities().getLast().timeEnd().toInstant())
                .isEqualTo(updated.activities().getLast().timeStart().toInstant().plusSeconds(3600));
    }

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
    void explicitSchemaValidatesAndSupportsRegistrationWithoutSmtp() {        assertThat(environment.getProperty("spring.jpa.hibernate.ddl-auto")).isEqualTo("validate");
        assertThat(emailService).isInstanceOf(LocalEmailService.class);
        authService.registerUser("NEON-TEST@example.com", "Strong!Pass123", "Neon Test");
        var user = users.findByEmail("neon-test@example.com").orElseThrow();
        assertThat(user.getRole()).isEqualTo(UserRole.ROLE_USER);
        assertThat(user.isVerified()).isTrue();
        assertThat(encoder.matches("Strong!Pass123", user.getPassword())).isTrue();
        assertThatThrownBy(() -> authService.registerUser("neon-test@example.com", "Other!Pass123", "Duplicate"))
                .isInstanceOf(EmailAlreadyExistsException.class);
    }
}
