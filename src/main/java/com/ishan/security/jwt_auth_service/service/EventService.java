package com.ishan.security.jwt_auth_service.service;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.ishan.security.jwt_auth_service.dto.request.ActivityCreateDTO;
import com.ishan.security.jwt_auth_service.dto.request.EventCreateDTO;
import com.ishan.security.jwt_auth_service.dto.response.EventResponseDTO;
import com.ishan.security.jwt_auth_service.dto.response.PersonSearchDTO;
import com.ishan.security.jwt_auth_service.exception.EventAccessDeniedException;
import com.ishan.security.jwt_auth_service.exception.EventNotFoundException;
import com.ishan.security.jwt_auth_service.exception.UserNotFoundException;
import com.ishan.security.jwt_auth_service.repository.ActivityJdbcRepository;
import com.ishan.security.jwt_auth_service.repository.EventJdbcRepository;
import com.ishan.security.jwt_auth_service.repository.ParticipantJdbcRepository;
import com.ishan.security.jwt_auth_service.repository.ParticipantJdbcRepository.Role;
import com.ishan.security.jwt_auth_service.repository.UserRepository;
import com.ishan.security.jwt_auth_service.repository.UserSearchJdbcRepository;

import lombok.RequiredArgsConstructor;

/**
 * Reads and mutates the public event catalogue stored in the Neon event tables.
 * The first activity of an event supplies the headline date, time and venue.
 */
@Service
@RequiredArgsConstructor
public class EventService {

    private static final String DEFAULT_LOCATION = "To be announced";
    private static final String DEFAULT_HELP_CONTACT = "hello@example.com";
    private static final int SEARCH_LIMIT = 8;

    private final EventJdbcRepository eventRepository;
    private final ActivityJdbcRepository activityRepository;
    private final ParticipantJdbcRepository participantRepository;
    private final UserSearchJdbcRepository userSearchRepository;
    private final UserRepository userRepository;

    /**
     * The caller's own feed. Membership decides visibility, so a brand-new account
     * starts empty and only sees the events it created or deliberately added.
     */
    @Transactional(readOnly = true)
    public List<EventResponseDTO> listEvents(Long viewerUserId) {
        if (viewerUserId == null) {
            return List.of();
        }
        return eventRepository.findByParticipant(viewerUserId).stream()
                .map(event -> toResponse(event, viewerUserId))
                .toList();
    }

    /**
     * Looks an event up by its id so it can be added to the caller's list. Any
     * signed-in account may look it up; the event is not visible to guests.
     */
    @Transactional(readOnly = true)
    public EventResponseDTO findEvent(long eventId, Long viewerUserId) {
        if (viewerUserId == null || !eventRepository.findById(eventId).isPresent()) {
            throw new EventNotFoundException(eventId);
        }
        return findEventFor(eventId, viewerUserId);
    }

    /** Adds somebody else's event to the caller's list. Repeating it is harmless. */
    @Transactional
    public EventResponseDTO joinEvent(long eventId, long userId) {
        eventRepository.findById(eventId).orElseThrow(() -> new EventNotFoundException(eventId));
        participantRepository.join(eventId, userId);
        return findEventFor(eventId, userId);
    }

    /** Removes the event from the caller's list only. The event keeps existing for its
     * creator and the other members; only the creator can delete it outright.
     */
    @Transactional
    public void leaveEvent(long eventId, long userId) {
        requireMember(eventId, userId);
        if (participantRepository.isCreator(eventId, userId)) {
            throw new IllegalArgumentException(
                    "You created this event, so it can only be deleted, not just removed from your list");
        }
        participantRepository.leave(eventId, userId);
    }

    /** Creates the event, its first activity and the host membership of the creator. */
    @Transactional
    public EventResponseDTO createEvent(EventCreateDTO request, long creatorUserId) {
        long eventId = eventRepository.create(request.getName().trim(),
                blankToNull(request.getDescription()),
                DEFAULT_HELP_CONTACT,
                creatorUserId);
        OffsetDateTime start = parseStart(request.getDate(), request.getTime(), null);
        activityRepository.create(eventId, request.getName().trim(), request.getVenue().trim(), start, start.plusHours(1));
        participantRepository.add(eventId, creatorUserId, Role.Host);
        return findEventFor(eventId, creatorUserId);
    }

    @Transactional
    public EventResponseDTO updateEvent(long eventId, EventCreateDTO request, long actorUserId) {
        requireHost(eventId, actorUserId);
        eventRepository.update(eventId, request.getName().trim(),
                blankToNull(request.getDescription()),
                null);
        activityRepository.findByEventId(eventId).stream().findFirst().ifPresent(first ->
                activityRepository.update(first.activityId(), first.activityName(), request.getVenue().trim(),
                        parseStart(request.getDate(), request.getTime(), first.timeStart())));
        return findEventFor(eventId, actorUserId);
    }

    @Transactional
    public void deleteEvent(long eventId, long actorUserId) {
        requireCreator(eventId, actorUserId);
        eventRepository.delete(eventId);
    }

    /**
     * Adds an account to the event team or moves an existing member to another role
     * (host, coordinator or participant). Only the creator may change the team.
     */
    @Transactional
    public EventResponseDTO addOrUpdateMember(long eventId, long userId, String role, long actorUserId) {
        requireCreator(eventId, actorUserId);
        if (userId == actorUserId) {
            throw new IllegalArgumentException("You already belong to this event as its creator");
        }
        if (!userRepository.existsById(userId)) {
            throw new UserNotFoundException("No account with that id was found");
        }
        participantRepository.assign(eventId, userId, Role.valueOf(role));
        return findEventFor(eventId, actorUserId);
    }

    /** Removes one account from the event; the event itself and its creator stay. */
    @Transactional
    public EventResponseDTO removeMember(long eventId, long userId, long actorUserId) {
        requireCreator(eventId, actorUserId);
        if (participantRepository.isCreator(eventId, userId)) {
            throw new IllegalArgumentException("The creator cannot be removed from their own event");
        }
        participantRepository.leave(eventId, userId);
        return findEventFor(eventId, actorUserId);
    }

    @Transactional
    public EventResponseDTO addActivity(long eventId, ActivityCreateDTO request, long actorUserId) {
        requireHost(eventId, actorUserId);
        OffsetDateTime start = parseStart(request.getDate(), request.getStart(), null);
        OffsetDateTime end = request.getEnd() == null || request.getEnd().isBlank()
                ? start.plusHours(1)
                : parseStart(request.getDate(), request.getEnd(), null);
        if (!end.isAfter(start)) {
            throw new IllegalArgumentException("The activity end time must be after its start time");
        }
        activityRepository.create(eventId, request.getName().trim(),
                blankToNull(request.getLocation()) == null ? DEFAULT_LOCATION : request.getLocation().trim(),
                start, end);
        return findEventFor(eventId, actorUserId);
    }

    @Transactional
    public EventResponseDTO deleteActivity(long eventId, long activityId, long actorUserId) {
        requireHost(eventId, actorUserId);
        if (!activityRepository.delete(activityId, eventId)) {
            throw new EventNotFoundException(activityId);
        }
        return findEventFor(eventId, actorUserId);
    }

    /**
     * Looks up accounts for the team picker. Only the event's creator may search, so
     * the account directory is never exposed to everybody.
     */
    @Transactional(readOnly = true)
    public List<PersonSearchDTO> searchPeople(long eventId, String query, long actorUserId) {
        requireCreator(eventId, actorUserId);
        String needle = query == null ? "" : query.trim();
        if (needle.length() < 2) {
            return List.of();
        }
        return userSearchRepository.search(needle, actorUserId, SEARCH_LIMIT).stream()
                .map(user -> new PersonSearchDTO(user.userId(), user.name(), user.email()))
                .toList();
    }

    private EventResponseDTO findEventFor(long eventId, Long viewerUserId) {
        return eventRepository.findById(eventId)
                .map(event -> toResponse(event, viewerUserId))
                .orElseThrow(() -> new EventNotFoundException(eventId));
    }

    /** Only the creator may delete the event or change who belongs to it. */
    private void requireCreator(long eventId, long actorUserId) {
        eventRepository.findById(eventId).orElseThrow(() -> new EventNotFoundException(eventId));
        if (!participantRepository.isCreator(eventId, actorUserId)) {
            throw new EventAccessDeniedException(eventId);
        }
    }

    private void requireHost(long eventId, long actorUserId) {
        eventRepository.findById(eventId).orElseThrow(() -> new EventNotFoundException(eventId));
        if (!participantRepository.isHost(eventId, actorUserId)) {
            throw new EventAccessDeniedException(eventId);
        }
    }

    /** The event must exist and sit in the caller's list. */
    private void requireMember(long eventId, long actorUserId) {
        eventRepository.findById(eventId).orElseThrow(() -> new EventNotFoundException(eventId));
        if (!participantRepository.isParticipant(eventId, actorUserId)) {
            throw new EventNotFoundException(eventId);
        }
    }

    private EventResponseDTO toResponse(EventJdbcRepository.Event event, Long viewerUserId) {
        List<EventResponseDTO.ActivityResponseDTO> activities = activityRepository
                .findByEventId(event.eventId()).stream()
                .map(activity -> new EventResponseDTO.ActivityResponseDTO(
                        activity.activityId(),
                        activity.activityName(),
                        activity.activityLocation(),
                        activity.timeStart(),
                        activity.timeEnd()))
                .toList();

        List<ParticipantJdbcRepository.ParticipantProfile> profiles = participantRepository
                .findProfilesByEventId(event.eventId());
        boolean owner = viewerUserId != null && viewerUserId.equals(event.createdBy());
        boolean joined = viewerUserId != null && profiles.stream()
                .anyMatch(person -> person.userId() == viewerUserId);
        // The creator runs the event; every host they add is an administrator of it.
        boolean canEdit = owner || (joined && profiles.stream()
                .anyMatch(person -> person.userId() == viewerUserId && person.role() == Role.Host));
        List<EventResponseDTO.PersonResponseDTO> people = profiles.stream()
                .map(person -> new EventResponseDTO.PersonResponseDTO(
                        person.userId(),
                        person.name(),
                        // Only accounts that administer the event need the addresses.
                        canEdit ? person.email() : null,
                        person.role().name(),
                        isCreator(event, person.userId())))
                .toList();

        return new EventResponseDTO(event.eventId(), event.eventName(), event.eventDescription(),
                event.helpContact(), activities, people, owner, joined, canEdit);
    }

    private static boolean isCreator(EventJdbcRepository.Event event, long userId) {
        return event.createdBy() != null && event.createdBy() == userId;
    }

    /** The UI sends a calendar day and wall-clock time, which are stored as the server zone. */
    private static OffsetDateTime parseStart(String date, String time, OffsetDateTime fallback) {
        if (date == null || date.isBlank() || time == null || time.isBlank()) {
            if (fallback != null) {
                return fallback;
            }
            throw new IllegalArgumentException("A date and a time are required");
        }
        return OffsetDateTime.of(LocalDate.parse(date), LocalTime.parse(time), ZoneOffset.UTC);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
