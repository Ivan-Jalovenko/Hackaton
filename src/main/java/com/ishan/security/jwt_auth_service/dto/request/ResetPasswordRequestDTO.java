package com.ishan.security.jwt_auth_service.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import com.ishan.security.jwt_auth_service.validation.Utf8ByteLength;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.ToString;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class ResetPasswordRequestDTO {

    @NotBlank(message = "Token is required")
    @Size(max = 128, message = "Token must not exceed 128 characters")
    @ToString.Exclude
    private String token;

    @NotBlank(message = "Password is required")
    @Size(min = 8, max = 72, message = "Password must be between 8 and 72 characters long")
    @Utf8ByteLength(max = 72, message = "Password must not exceed 72 UTF-8 bytes")
    @Pattern(regexp = "^(?=.*[0-9])(?=.*[a-z])(?=.*[A-Z])(?=.*[^a-zA-Z0-9]).*$", message = "Password must contain uppercase, lowercase, number, and special character")
    @Schema(example = "SecureP@ss123", accessMode = Schema.AccessMode.WRITE_ONLY)
    @ToString.Exclude
    private String newPassword;
}
