package com.ishan.security.jwt_auth_service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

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
import com.ishan.security.jwt_auth_service.dto.response.PersonSearchDTO;
import com.ishan.security.jwt_auth_service.enums.UserRole;
import com.ishan.security.jwt_auth_service.exception.EmailAlreadyExistsException;
import com.ishan.security.jwt_auth_service.exception.EventAccessDeniedException;
import com.ishan.security.jwt_auth_service.exception.EventNotFoundException;
import com.ishan.security.jwt_auth_service.exception.UserNotFoundException;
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
        assertThat(created.canEdit()).isTrue();
        assertThat(created.people()).extracting(EventResponseDTO.PersonResponseDTO::name,
                EventResponseDTO.PersonResponseDTO::role, EventResponseDTO.PersonResponseDTO::creator)
                .containsExactly(tuple("Creator", "Host", true));
        assertThat(eventService.listEvents(null)).isEmpty();
        assertThat(eventService.listEvents(userId))
                .extracting(EventResponseDTO::id).containsExactly(created.id());
        assertThat(eventService.listEvents(userId))
                .filteredOn(event -> event.id() == created.id())
                .extracting(EventResponseDTO::owner, EventResponseDTO::joined)
                .containsExactly(tuple(true, true));
    }

    @Test
    void anEventSharedByLinkBecomesPartOfTheCallersOwnList() {
        authService.registerUser("host2@example.com", "Strong!Pass123", "Host Two");
        authService.registerUser("joiner@example.com", "Strong!Pass123", "Joiner");
        long hostId = users.findByEmail("host2@example.com").orElseThrow().getUserId();
        long joinerId = users.findByEmail("joiner@example.com").orElseThrow().getUserId();
        long eventId = eventService.createEvent(
                new EventCreateDTO("Shared meetup", null, "Hall", "2027-05-12", "09:00"), hostId).id();

        assertThat(eventService.listEvents(joinerId)).isEmpty();
        var found = eventService.findEvent(eventId, joinerId);
        assertThat(found.name()).isEqualTo("Shared meetup");
        assertThat(found.joined()).isFalse();

        var joined = eventService.joinEvent(eventId, joinerId);

        assertThat(joined.joined()).isTrue();
        assertThat(joined.owner()).isFalse();
        assertThat(joined.canEdit()).isFalse();
        assertThat(eventService.listEvents(joinerId)).extracting(EventResponseDTO::id)
                .containsExactly(eventId);
        assertThat(eventService.listEvents(hostId)).extracting(EventResponseDTO::id)
                .containsExactly(eventId);

        eventService.joinEvent(eventId, joinerId);
        assertThat(participants.findByEventId(eventId)).hasSize(2);
    }

    @Test
    void removingAnEventFromTheListKeepsItForEveryoneElse() {
        authService.registerUser("owner2@example.com", "Strong!Pass123", "Owner Two");
        authService.registerUser("member@example.com", "Strong!Pass123", "Member");
        long ownerId = users.findByEmail("owner2@example.com").orElseThrow().getUserId();
        long memberId = users.findByEmail("member@example.com").orElseThrow().getUserId();
        long eventId = eventService.createEvent(
                new EventCreateDTO("Kept around", null, "Hall", "2027-05-12", "09:00"), ownerId).id();
        eventService.joinEvent(eventId, memberId);

        eventService.leaveEvent(eventId, memberId);

        assertThat(eventService.listEvents(memberId)).isEmpty();
        assertThat(eventService.listEvents(ownerId)).extracting(EventResponseDTO::id)
                .containsExactly(eventId);
        assertThat(events.findById(eventId)).isPresent();
        assertThatThrownBy(() -> eventService.leaveEvent(eventId, memberId))
                .isInstanceOf(EventNotFoundException.class);
    }

    @Test
    void theCreatorCannotOnlyLeaveBecauseTheyMustDeleteInstead() {
        authService.registerUser("solo@example.com", "Strong!Pass123", "Solo");
        long userId = users.findByEmail("solo@example.com").orElseThrow().getUserId();
        long eventId = eventService.createEvent(
                new EventCreateDTO("Mine", null, "Hall", "2027-05-12", "09:00"), userId).id();

        assertThatThrownBy(() -> eventService.leaveEvent(eventId, userId))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("deleted");

        eventService.deleteEvent(eventId, userId);
        assertThat(events.findById(eventId)).isEmpty();
        assertThat(eventService.listEvents(userId)).isEmpty();
    }

    @Test
    void aMemberCannotDeleteTheEventForEveryone() {
        authService.registerUser("owner3@example.com", "Strong!Pass123", "Owner Three");
        authService.registerUser("visitor@example.com", "Strong!Pass123", "Visitor");
        long ownerId = users.findByEmail("owner3@example.com").orElseThrow().getUserId();
        long visitorId = users.findByEmail("visitor@example.com").orElseThrow().getUserId();
        long eventId = eventService.createEvent(
                new EventCreateDTO("Protected", null, "Hall", "2027-05-12", "09:00"), ownerId).id();
        eventService.joinEvent(eventId, visitorId);

        assertThatThrownBy(() -> eventService.deleteEvent(eventId, visitorId))
                .isInstanceOf(EventAccessDeniedException.class);
        assertThatThrownBy(() -> eventService.updateEvent(eventId,
                new EventCreateDTO("Hijacked", null, "Hall", "2027-05-12", "09:00"), visitorId))
                .isInstanceOf(EventAccessDeniedException.class);
        assertThat(events.findById(eventId)).isPresent();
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
    void theCreatorCanSearchPeopleAndBuildTheEventTeam() {
        authService.registerUser("lead@example.com", "Strong!Pass123", "Team Lead");
        authService.registerUser("anna.coordinator@example.com", "Strong!Pass123", "Anna Coordinator");
        authService.registerUser("pete.helper@example.com", "Strong!Pass123", "Pete Helper");
        long leadId = users.findByEmail("lead@example.com").orElseThrow().getUserId();
        long annaId = users.findByEmail("anna.coordinator@example.com").orElseThrow().getUserId();
        long peteId = users.findByEmail("pete.helper@example.com").orElseThrow().getUserId();
        long eventId = eventService.createEvent(
                new EventCreateDTO("Team event", null, "Hall", "2027-05-12", "09:00"), leadId).id();

        assertThat(eventService.searchPeople(eventId, "a", leadId)).isEmpty();
        assertThat(eventService.searchPeople(eventId, "anna", leadId))
                .extracting(PersonSearchDTO::name).containsExactly("Anna Coordinator");
        assertThat(eventService.searchPeople(eventId, "example.com", leadId))
                .extracting(PersonSearchDTO::id).doesNotContain(leadId);
        assertThatThrownBy(() -> eventService.searchPeople(eventId, "anna", annaId))
                .isInstanceOf(EventAccessDeniedException.class);

        var withCoordinator = eventService.addOrUpdateMember(eventId, annaId, "Coordinator", leadId);
        assertThat(withCoordinator.people())
                .extracting(EventResponseDTO.PersonResponseDTO::name, EventResponseDTO.PersonResponseDTO::role)
                .containsExactly(tuple("Team Lead", "Host"), tuple("Anna Coordinator", "Coordinator"));
        assertThat(withCoordinator.people()).filteredOn(EventResponseDTO.PersonResponseDTO::creator)
                .extracting(EventResponseDTO.PersonResponseDTO::name).containsExactly("Team Lead");

        var withParticipant = eventService.addOrUpdateMember(eventId, peteId, "Participant", leadId);
        assertThat(withParticipant.people()).hasSize(3);
        assertThat(eventService.listEvents(peteId)).extracting(EventResponseDTO::id).containsExactly(eventId);

        var moved = eventService.addOrUpdateMember(eventId, peteId, "Host", leadId);
        assertThat(moved.people())
                .filteredOn(person -> person.name().equals("Pete Helper"))
                .extracting(EventResponseDTO.PersonResponseDTO::role).containsExactly("Host");
        assertThat(participants.findByEventId(eventId)).hasSize(3);

        // A host the creator added may now run the event; a coordinator still may not.
        assertThat(eventService.findEvent(eventId, leadId).canEdit()).isTrue();
        assertThat(eventService.findEvent(eventId, peteId).canEdit()).isTrue();
        assertThat(eventService.findEvent(eventId, annaId).canEdit()).isFalse();
        var editedByHost = eventService.updateEvent(eventId,
                new EventCreateDTO("Team event, revised", null, "Hall", "2027-05-12", "09:00"), peteId);
        assertThat(editedByHost.name()).isEqualTo("Team event, revised");
        assertThatThrownBy(() -> eventService.updateEvent(eventId,
                new EventCreateDTO("Not allowed", null, "Hall", "2027-05-12", "09:00"), annaId))
                .isInstanceOf(EventAccessDeniedException.class);

        var afterRemoval = eventService.removeMember(eventId, peteId, leadId);
        assertThat(afterRemoval.people()).hasSize(2);
        assertThat(eventService.listEvents(peteId)).isEmpty();
        assertThat(events.findById(eventId)).isPresent();

        assertThatThrownBy(() -> eventService.addOrUpdateMember(eventId, peteId, "Host", annaId))
                .isInstanceOf(EventAccessDeniedException.class);
        assertThatThrownBy(() -> eventService.removeMember(eventId, leadId, leadId))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("creator");
        assertThatThrownBy(() -> eventService.addOrUpdateMember(eventId, leadId, "Participant", leadId))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> eventService.addOrUpdateMember(eventId, 987654L, "Host", leadId))
                .isInstanceOf(UserNotFoundException.class);
    }

    @Test
    void anEventCanHoldManyActivitiesAndOneCanBeRemovedOnItsOwn() {
        authService.registerUser("multi@example.com", "Strong!Pass123", "Multi");
        long userId = users.findByEmail("multi@example.com").orElseThrow().getUserId();
        long eventId = eventService.createEvent(
                new EventCreateDTO("Conference", null, "Hall", "2027-05-12", "09:00"), userId).id();

        eventService.addActivity(eventId,
                new ActivityCreateDTO("Opening keynote", "Main hall", "2027-05-12", "10:00", "11:00"), userId);
        eventService.addActivity(eventId,
                new ActivityCreateDTO("Lunch", "Atrium", "2027-05-12", "12:00", "13:00"), userId);
        var withThree = eventService.addActivity(eventId,
                new ActivityCreateDTO("Panel", "Room B", "2027-05-12", "14:00", "15:30"), userId);

        assertThat(withThree.activities()).extracting(EventResponseDTO.ActivityResponseDTO::name)
                .containsExactly("Conference", "Opening keynote", "Lunch", "Panel");

        long lunchId = withThree.activities().stream()
                .filter(activity -> activity.name().equals("Lunch"))
                .findFirst().orElseThrow().id();
        var afterRemoval = eventService.deleteActivity(eventId, lunchId, userId);

        assertThat(afterRemoval.activities()).extracting(EventResponseDTO.ActivityResponseDTO::name)
                .containsExactly("Conference", "Opening keynote", "Panel");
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
        long eventId = events.create("Schedule", null, null, null);
        long otherEventId = events.create("Other event", null, null, null);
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
        long eventId = events.create("Gather", null, null, userId);

        participants.add(eventId, userId, ParticipantJdbcRepository.Role.Host);

        var event = new EventJdbcRepository.Event(eventId, "Gather", null, null, userId);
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
