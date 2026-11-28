package com.ishan.security.jwt_auth_service.dto.response;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.ToString;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class JwtTokensDTO {
    @ToString.Exclude
    private String accessToken;
    @ToString.Exclude
    private String refreshToken;
}
