package com.ishan.security.jwt_auth_service.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.stream.Stream;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.ishan.security.jwt_auth_service.dto.request.ForgotPasswordRequestDTO;
import com.ishan.security.jwt_auth_service.dto.request.ResendEmailRequestDTO;
import com.ishan.security.jwt_auth_service.dto.request.ResetPasswordRequestDTO;
import com.ishan.security.jwt_auth_service.dto.response.JwtTokensDTO;
import com.ishan.security.jwt_auth_service.dto.response.LoginResponseDTO;
import com.ishan.security.jwt_auth_service.dto.user.UserLoginDTO;
import com.ishan.security.jwt_auth_service.dto.user.UserRegisterDTO;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;

class AuthenticationDtoValidationTest {
    private static ValidatorFactory factory;
    private static Validator validator;

    @BeforeAll
    static void createValidator() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void closeValidator() {
        factory.close();
    }

    @Test
    void acceptsPasswordsAtTheBcryptByteBoundary() {
        Stream.of("Aa1!" + "a".repeat(68), "Aa1!" + "я".repeat(34)).forEach(password -> {
            assertThat(validator.validate(new UserRegisterDTO("user@example.com", "User", password))).isEmpty();
            assertThat(validator.validate(new UserLoginDTO("user@example.com", password))).isEmpty();
            assertThat(validator.validate(new ResetPasswordRequestDTO("token", password))).isEmpty();
        });
    }

    @Test
    void rejectsPasswordsExceedingBcryptByteLimitOnEveryPasswordEndpoint() {
        Stream.of("Aa1!" + "a".repeat(69), "Aa1!" + "я".repeat(35), "Aa1!" + "😀".repeat(18))
                .forEach(password -> {
                    assertThat(validator.validate(new UserRegisterDTO("user@example.com", "User", password)))
                            .anyMatch(violation -> violation.getPropertyPath().toString().equals("password"));
                    assertThat(validator.validate(new UserLoginDTO("user@example.com", password)))
                            .anyMatch(violation -> violation.getPropertyPath().toString().equals("password"));
                    assertThat(validator.validate(new ResetPasswordRequestDTO("token", password)))
                            .anyMatch(violation -> violation.getPropertyPath().toString().equals("newPassword"));
                });
    }

    @Test
    void rejectsAnEmailLongerThanTheDatabaseColumnOnEveryEmailEndpoint() {
        String email = "a".repeat(64) + "@" + "b".repeat(60) + "." + "c".repeat(21) + ".com";
        Stream.of(new UserRegisterDTO(email, "User", "SecureP@ss123"),
                new UserLoginDTO(email, "SecureP@ss123"),
                new ForgotPasswordRequestDTO(email), new ResendEmailRequestDTO(email))
                .forEach(dto -> assertThat(validator.validate(dto))
                        .anyMatch(violation -> violation.getPropertyPath().toString().equals("email")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "not-an-email"})
    void validatesLoginEmail(String email) {
        assertThat(validator.validate(new UserLoginDTO(email, "SecureP@ss123")))
                .anyMatch(violation -> violation.getPropertyPath().toString().equals("email"));
    }

    @Test
    void dtoToStringDoesNotExposePasswordsOrBearerTokens() {
        String secret = "secret-unique-value";
        Stream.of(new UserRegisterDTO("user@example.com", "User", secret),
                new UserLoginDTO("user@example.com", secret),
                new ResetPasswordRequestDTO(secret, secret),
                new JwtTokensDTO(secret, secret), new LoginResponseDTO(secret))
                .forEach(dto -> assertThat(dto.toString()).doesNotContain(secret));
    }
}
