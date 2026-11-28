package com.ishan.security.jwt_auth_service.dto.response;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * Read model for the public event catalogue. Activities are ordered by their start time.
 */
public record EventResponseDTO(
        long id,
        String name,
        String description,
        String helpContact,
        List<ActivityResponseDTO> activities,
        List<PersonResponseDTO> people,
        boolean owner) {

    public record ActivityResponseDTO(
            long id,
            String name,
            String location,
            OffsetDateTime timeStart,
            OffsetDateTime timeEnd) {
    }

    public record PersonResponseDTO(String name, String role) {
    }
}
