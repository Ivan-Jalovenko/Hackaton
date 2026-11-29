package com.ishan.security.jwt_auth_service.dto.response;

/** One account the host can pick when building the event team. */
public record PersonSearchDTO(long id, String name, String email) {
}
