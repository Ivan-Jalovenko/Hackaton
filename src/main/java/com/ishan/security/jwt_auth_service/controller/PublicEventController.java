package com.ishan.security.jwt_auth_service.controller;

import java.time.Instant;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.ishan.security.jwt_auth_service.dto.request.ActivityCreateDTO;
import com.ishan.security.jwt_auth_service.dto.request.EventCreateDTO;
import com.ishan.security.jwt_auth_service.dto.request.MemberUpsertDTO;
import com.ishan.security.jwt_auth_service.dto.response.ApiResponseDTO;
import com.ishan.security.jwt_auth_service.dto.response.EventResponseDTO;
import com.ishan.security.jwt_auth_service.dto.response.PersonSearchDTO;
import com.ishan.security.jwt_auth_service.exception.EventAccessDeniedException;
import com.ishan.security.jwt_auth_service.model.UserPrincipal;
import com.ishan.security.jwt_auth_service.service.EventService;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/**
 * Event catalogue API. Reading is public; changing an event requires the signed-in
 * host account, which {@link EventService} verifies against the participants table.
 */
@RestController
@RequestMapping("/api/v1/events")
@RequiredArgsConstructor
public class PublicEventController {

    private final EventService eventService;

    @GetMapping
    public ApiResponseDTO<List<EventResponseDTO>> listEvents(@AuthenticationPrincipal UserPrincipal principal,
            HttpServletRequest request) {
        return ok("Events loaded",
                eventService.listEvents(principal == null ? null : principal.getUser().getUserId()), request);
    }

    @GetMapping("/{eventId}")
    public ApiResponseDTO<EventResponseDTO> getEvent(@PathVariable long eventId,
            @AuthenticationPrincipal UserPrincipal principal, HttpServletRequest request) {
        return ok("Event loaded", eventService.findEvent(eventId,
                principal == null ? null : principal.getUser().getUserId()), request);
    }

    @PostMapping
    public ResponseEntity<ApiResponseDTO<EventResponseDTO>> createEvent(@Valid @RequestBody EventCreateDTO body,
            @AuthenticationPrincipal UserPrincipal principal, HttpServletRequest request) {
        EventResponseDTO event = eventService.createEvent(body, principal.getUser().getUserId());
        return ResponseEntity.status(HttpStatus.CREATED).body(ok("Event created", event, request));
    }

    @PutMapping("/{eventId}")
    public ApiResponseDTO<EventResponseDTO> updateEvent(@PathVariable long eventId,
            @Valid @RequestBody EventCreateDTO body, @AuthenticationPrincipal UserPrincipal principal,
            HttpServletRequest request) {
        return ok("Event updated", eventService.updateEvent(eventId, body, principal.getUser().getUserId()), request);
    }

    @DeleteMapping("/{eventId}")
    public ApiResponseDTO<Object> deleteEvent(@PathVariable long eventId,
            @AuthenticationPrincipal UserPrincipal principal, HttpServletRequest request) {
        eventService.deleteEvent(eventId, principal.getUser().getUserId());
        return ok("Event deleted", null, request);
    }

    /** Adds somebody else's event to the caller's list; the lookup is by event id. */
    @PostMapping("/{eventId}/join")
    public ApiResponseDTO<EventResponseDTO> joinEvent(@PathVariable long eventId,
            @AuthenticationPrincipal UserPrincipal principal, HttpServletRequest request) {
        return ok("Event added to your list",
                eventService.joinEvent(eventId, principal.getUser().getUserId()), request);
    }

    /** Removes the event from the caller's list only; the event itself stays. */
    @DeleteMapping("/{eventId}/membership")
    public ApiResponseDTO<Object> leaveEvent(@PathVariable long eventId,
            @AuthenticationPrincipal UserPrincipal principal, HttpServletRequest request) {
        eventService.leaveEvent(eventId, principal.getUser().getUserId());
        return ok("Event removed from your list", null, request);
    }

    @PostMapping("/{eventId}/activities")
    public ResponseEntity<ApiResponseDTO<EventResponseDTO>> addActivity(@PathVariable long eventId,
            @Valid @RequestBody ActivityCreateDTO body, @AuthenticationPrincipal UserPrincipal principal,
            HttpServletRequest request) {
        EventResponseDTO event = eventService.addActivity(eventId, body, principal.getUser().getUserId());
        return ResponseEntity.status(HttpStatus.CREATED).body(ok("Activity added", event, request));
    }

    @DeleteMapping("/{eventId}/activities/{activityId}")
    public ApiResponseDTO<EventResponseDTO> deleteActivity(@PathVariable long eventId, @PathVariable long activityId,
            @AuthenticationPrincipal UserPrincipal principal, HttpServletRequest request) {
        return ok("Activity removed",
                eventService.deleteActivity(eventId, activityId, principal.getUser().getUserId()), request);
    }

    /** Account search for the team picker; only the event's creator may use it. */
    @GetMapping("/{eventId}/people")
    public ApiResponseDTO<List<PersonSearchDTO>> searchPeople(@PathVariable long eventId,
            @RequestParam(name = "query", defaultValue = "") String query,
            @AuthenticationPrincipal UserPrincipal principal, HttpServletRequest request) {
        return ok("Accounts loaded",
                eventService.searchPeople(eventId, query, requireAccount(principal, eventId)), request);
    }

    /** Adds an account to the event team or changes the role it already has. */
    @PutMapping("/{eventId}/members/{userId}")
    public ApiResponseDTO<EventResponseDTO> assignMember(@PathVariable long eventId, @PathVariable long userId,
            @Valid @RequestBody MemberUpsertDTO body, @AuthenticationPrincipal UserPrincipal principal,
            HttpServletRequest request) {
        return ok("Team updated",
                eventService.addOrUpdateMember(eventId, userId, body.getRole(),
                        requireAccount(principal, eventId)),
                request);
    }

    /** Removes one account from the event team; the event stays with its creator. */
    @DeleteMapping("/{eventId}/members/{userId}")
    public ApiResponseDTO<EventResponseDTO> removeMember(@PathVariable long eventId, @PathVariable long userId,
            @AuthenticationPrincipal UserPrincipal principal, HttpServletRequest request) {
        return ok("Member removed",
                eventService.removeMember(eventId, userId, requireAccount(principal, eventId)), request);
    }

    private static long requireAccount(UserPrincipal principal, long eventId) {
        if (principal == null) {
            throw new EventAccessDeniedException(eventId);
        }
        return principal.getUser().getUserId();
    }

    private static <T> ApiResponseDTO<T> ok(String message, T data, HttpServletRequest request) {
        return ApiResponseDTO.<T>builder()
                .status("success")
                .message(message)
                .data(data)
                .timestamp(Instant.now())
                .path(request.getRequestURI())
                .build();
    }
}
