package com.ishan.security.jwt_auth_service.exception;

/** Raised when an event id does not exist in the catalogue. */
public class EventNotFoundException extends RuntimeException {

    public EventNotFoundException(long eventId) {
        super("Event " + eventId + " was not found");
    }
}
