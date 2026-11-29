package com.ishan.security.jwt_auth_service.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Adds an account to an event, or changes the role it already has. */
@Data
@AllArgsConstructor
@NoArgsConstructor
public class MemberUpsertDTO {

    /** One of {@code Host}, {@code Coordinator} or {@code Participant}. */
    @NotBlank(message = "A role is required")
    @Pattern(regexp = "Host|Coordinator|Participant", message = "Role must be Host, Coordinator or Participant")
    private String role;
}
