package com.ishan.security.jwt_auth_service.dto.response;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * Read model for one event. `owner` means the caller created the event, `joined`
 * means the event is in the caller's list. A creator is always joined too.
 */
public record EventResponseDTO(
        long id,
        String name,
        String description,
        String helpContact,
        List<ActivityResponseDTO> activities,
        List<PersonResponseDTO> people,
        boolean owner,
        boolean joined) {

    public record ActivityResponseDTO(
            long id,
            String name,
            String location,
            OffsetDateTime timeStart,
            OffsetDateTime timeEnd) {
    }

    /** One membership row: the account, its display name and the role it plays. */
    public record PersonResponseDTO(long id, String name, String email, String role, boolean creator) {
    }
}
