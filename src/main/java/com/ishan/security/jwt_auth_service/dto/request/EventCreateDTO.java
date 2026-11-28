package com.ishan.security.jwt_auth_service.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class EventCreateDTO {

    @NotBlank(message = "Event name is required")
    @Size(min = 2, max = 255, message = "Event name must be between 2 and 255 characters")
    private String name;

    @Size(max = 5000, message = "Description must not exceed 5000 characters")
    private String description;

    @NotBlank(message = "Venue is required")
    @Size(max = 255, message = "Venue must not exceed 255 characters")
    private String venue;

    /** ISO calendar day, for example {@code 2027-05-12}. */
    @NotBlank(message = "Date is required")
    @Pattern(regexp = "\\d{4}-\\d{2}-\\d{2}", message = "Date must use the yyyy-MM-dd format")
    private String date;

    /** Wall-clock start time, for example {@code 09:00}. */
    @NotBlank(message = "Start time is required")
    @Pattern(regexp = "\\d{2}:\\d{2}", message = "Time must use the HH:mm format")
    private String time;
}
