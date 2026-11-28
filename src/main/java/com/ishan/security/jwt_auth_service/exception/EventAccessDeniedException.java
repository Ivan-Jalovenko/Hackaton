package com.ishan.security.jwt_auth_service.exception;

/** Raised when a signed-in user tries to change an event they do not host. */
public class EventAccessDeniedException extends RuntimeException {

    public EventAccessDeniedException(long eventId) {
        super("Only the host of event " + eventId + " can change it");
    }
}
