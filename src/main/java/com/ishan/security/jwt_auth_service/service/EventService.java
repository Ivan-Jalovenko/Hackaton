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
import com.ishan.security.jwt_auth_service.exception.EventAccessDeniedException;
import com.ishan.security.jwt_auth_service.exception.EventNotFoundException;
import com.ishan.security.jwt_auth_service.repository.ActivityJdbcRepository;
import com.ishan.security.jwt_auth_service.repository.EventJdbcRepository;
import com.ishan.security.jwt_auth_service.repository.ParticipantJdbcRepository;
import com.ishan.security.jwt_auth_service.repository.ParticipantJdbcRepository.Role;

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

    private final EventJdbcRepository eventRepository;
    private final ActivityJdbcRepository activityRepository;
    private final ParticipantJdbcRepository participantRepository;

    @Transactional(readOnly = true)
    public List<EventResponseDTO> listEvents(Long viewerUserId) {
        if (viewerUserId == null) {
            return List.of();
        }
        return eventRepository.findByHost(viewerUserId).stream()
                .map(event -> toResponse(event, viewerUserId))
                .toList();
    }

    /** An event is only readable by the account that created it. */
    @Transactional(readOnly = true)
    public EventResponseDTO findEvent(long eventId, Long viewerUserId) {
        if (viewerUserId == null || !participantRepository.isHost(eventId, viewerUserId)) {
            throw new EventNotFoundException(eventId);
        }
        return findEventFor(eventId, viewerUserId);
    }

    /** Creates the event, its first activity and the host membership of the creator. */
    @Transactional
    public EventResponseDTO createEvent(EventCreateDTO request, long creatorUserId) {
        long eventId = eventRepository.create(request.getName().trim(),
                blankToNull(request.getDescription()),
                DEFAULT_HELP_CONTACT);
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
        requireHost(eventId, actorUserId);
        eventRepository.delete(eventId);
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

    private EventResponseDTO findEventFor(long eventId, Long viewerUserId) {
        return eventRepository.findById(eventId)
                .map(event -> toResponse(event, viewerUserId))
                .orElseThrow(() -> new EventNotFoundException(eventId));
    }

    private void requireHost(long eventId, long actorUserId) {
        eventRepository.findById(eventId).orElseThrow(() -> new EventNotFoundException(eventId));
        if (!participantRepository.isHost(eventId, actorUserId)) {
            throw new EventAccessDeniedException(eventId);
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
        List<EventResponseDTO.PersonResponseDTO> people = profiles.stream()
                .map(person -> new EventResponseDTO.PersonResponseDTO(person.name(), person.role().name()))
                .toList();
        boolean owner = viewerUserId != null && profiles.stream()
                .anyMatch(person -> person.userId() == viewerUserId && person.role() == Role.Host);

        return new EventResponseDTO(event.eventId(), event.eventName(), event.eventDescription(),
                event.helpContact(), activities, people, owner);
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
