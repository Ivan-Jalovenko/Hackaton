package com.ishan.security.jwt_auth_service.validation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

/** Limits encoded length, since BCrypt accepts at most 72 UTF-8 bytes. */
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.ANNOTATION_TYPE})
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = Utf8ByteLengthValidator.class)
public @interface Utf8ByteLength {
    String message() default "Must not exceed {max} UTF-8 bytes";

    int max();

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
