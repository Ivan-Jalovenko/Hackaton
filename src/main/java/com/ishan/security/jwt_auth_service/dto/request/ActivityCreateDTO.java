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
public class ActivityCreateDTO {

    @NotBlank(message = "Activity name is required")
    @Size(max = 255, message = "Activity name must not exceed 255 characters")
    private String name;

    @Size(max = 255, message = "Location must not exceed 255 characters")
    private String location;

    /** ISO calendar day, for example {@code 2027-05-12}. */
    @NotBlank(message = "Date is required")
    @Pattern(regexp = "\\d{4}-\\d{2}-\\d{2}", message = "Date must use the yyyy-MM-dd format")
    private String date;

    /** Wall-clock start time, for example {@code 09:00}. */
    @NotBlank(message = "Start time is required")
    @Pattern(regexp = "\\d{2}:\\d{2}", message = "Start time must use the HH:mm format")
    private String start;

    /** Wall-clock end time; defaults to one hour after the start when omitted. */
    @Pattern(regexp = "\\d{2}:\\d{2}", message = "End time must use the HH:mm format")
    private String end;
}
