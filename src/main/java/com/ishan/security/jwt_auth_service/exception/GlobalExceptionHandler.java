package com.ishan.security.jwt_auth_service.exception;

import java.time.Instant;
import java.util.stream.Collectors;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AccountStatusException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import com.ishan.security.jwt_auth_service.dto.response.ApiResponseDTO;

import io.jsonwebtoken.JwtException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import java.util.UUID;

@RestControllerAdvice
@Slf4j
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

        // Preserve Spring MVC's 400/404/405/415 statuses and protocol headers.
        @Override
        protected ResponseEntity<Object> handleExceptionInternal(Exception ex, Object body,
                        HttpHeaders headers, HttpStatusCode statusCode, WebRequest request) {
                String message = ex instanceof MethodArgumentNotValidException validation
                                ? validation.getBindingResult().getFieldErrors().stream()
                                                .map(err -> err.getField() + ": " + err.getDefaultMessage())
                                                .collect(Collectors.joining(", "))
                                : HttpStatus.valueOf(statusCode.value()).getReasonPhrase();
                String path = ((ServletWebRequest) request).getRequest().getRequestURI();
                ApiResponseDTO<Object> response = ApiResponseDTO.builder()
                                .status("error")
                                .message(message)
                                .timestamp(Instant.now())
                                .path(path)
                                .data(null)
                                .build();
                return new ResponseEntity<>(response, headers, statusCode);
        }

        // Handle generic exceptions - avoid leaking internal details
        @ExceptionHandler(Exception.class)
        public ResponseEntity<ApiResponseDTO<Object>> handleException(
                        Exception ex,
                        HttpServletRequest request,
                        HttpServletResponse responseHttp) {

                String correlationId = UUID.randomUUID().toString();
                // Log full stack trace with correlation id for troubleshooting
                log.error("Unhandled exception. correlationId={}", correlationId, ex);

                // Include correlation id in response headers for client supportability
                responseHttp.setHeader("X-Correlation-Id", correlationId);

                ApiResponseDTO<Object> response = ApiResponseDTO.builder()
                                .status("error")
                                .message("Internal server error")
                                .timestamp(Instant.now())
                                .path(request.getRequestURI())
                                .data(null)
                                .build();

                return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        }

        // Handle email already exists exception
        @ExceptionHandler(EmailAlreadyExistsException.class)
        public ResponseEntity<ApiResponseDTO<Object>> handleEmailAlreadyExists(
                        EmailAlreadyExistsException ex,
                        HttpServletRequest request) {

                ApiResponseDTO<Object> response = ApiResponseDTO.builder()
                                .status("error")
                                .message(ex.getMessage())
                                .timestamp(Instant.now())
                                .path(request.getRequestURI())
                                .data(null)
                                .build();

                return ResponseEntity.status(HttpStatus.CONFLICT).body(response);
        }

        // Handle bad credentials
        @ExceptionHandler({BadCredentialsException.class, AccountStatusException.class})
        public ResponseEntity<ApiResponseDTO<Object>> handleBadCredentials(
                        AuthenticationException ex,
                        HttpServletRequest request) {

                ApiResponseDTO<Object> response = ApiResponseDTO.builder()
                                .status("error")
                                .message("Invalid credentials or token")
                                .path(request.getRequestURI())
                                .timestamp(Instant.now())
                                .data(null)
                                .build();

                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
        }

        // Handle Jwt invildations
        @ExceptionHandler(JwtException.class)
        public ResponseEntity<ApiResponseDTO<Object>> handleJwtException(
                        JwtException ex,
                        HttpServletRequest request) {

                ApiResponseDTO<Object> response = ApiResponseDTO.builder()
                                .status("error")
                                .message("Invalid or expired token")
                                .path(request.getRequestURI())
                                .timestamp(Instant.now())
                                .data(null)
                                .build();

                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
        }

        // Handle email not sending
        @ExceptionHandler(EmailSendingException.class)
        public ResponseEntity<ApiResponseDTO<Object>> handleEmailSending(
                        EmailSendingException ex,
                        HttpServletRequest request) {

                ApiResponseDTO<Object> response = ApiResponseDTO.builder()
                                .status("error")
                                .message("Email delivery is temporarily unavailable. Please try again later.")
                                .timestamp(Instant.now())
                                .path(request.getRequestURI())
                                .data(null)
                                .build();

                return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(response);
        }

        // Handle user not found exception
        @ExceptionHandler(UserNotFoundException.class)
        public ResponseEntity<ApiResponseDTO<Object>> handleUserNotFound(
                        UserNotFoundException ex,
                        HttpServletRequest request) {

                ApiResponseDTO<Object> response = ApiResponseDTO.builder()
                                .status("error")
                                .message(ex.getMessage())
                                .timestamp(Instant.now())
                                .path(request.getRequestURI())
                                .data(null)
                                .build();

                return ResponseEntity.status(HttpStatus.NOT_FOUND).body(response);
        }

        // Handle invalid refresh token exception
        @ExceptionHandler(InvalidRefreshTokenException.class)        public ResponseEntity<ApiResponseDTO<Object>> handleInvalidRefreshToken(
                        InvalidRefreshTokenException ex,
                        HttpServletRequest request) {

                ApiResponseDTO<Object> response = ApiResponseDTO.builder()
                                .status("error")
                                .message(ex.getMessage())
                                .timestamp(java.time.Instant.now())
                                .path(request.getRequestURI())
                                .data(null)
                                .build();

                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
        }

        // Handle missing events and activities from the catalogue
        @ExceptionHandler(EventNotFoundException.class)
        public ResponseEntity<ApiResponseDTO<Object>> handleEventNotFound(
                        EventNotFoundException ex,
                        HttpServletRequest request) {

                ApiResponseDTO<Object> response = ApiResponseDTO.builder()
                                .status("error")
                                .message(ex.getMessage())
                                .timestamp(Instant.now())
                                .path(request.getRequestURI())
                                .data(null)
                                .build();

                return ResponseEntity.status(HttpStatus.NOT_FOUND).body(response);
        }

        // Handle attempts to change an event without hosting it
        @ExceptionHandler(EventAccessDeniedException.class)
        public ResponseEntity<ApiResponseDTO<Object>> handleEventAccessDenied(
                        EventAccessDeniedException ex,
                        HttpServletRequest request) {

                ApiResponseDTO<Object> response = ApiResponseDTO.builder()
                                .status("error")
                                .message(ex.getMessage())
                                .timestamp(Instant.now())
                                .path(request.getRequestURI())
                                .data(null)
                                .build();

                return ResponseEntity.status(HttpStatus.FORBIDDEN).body(response);
        }

        // Handle invalid values rejected while building an event or activity
        @ExceptionHandler(IllegalArgumentException.class)
        public ResponseEntity<ApiResponseDTO<Object>> handleIllegalArgument(
                        IllegalArgumentException ex,
                        HttpServletRequest request) {

                ApiResponseDTO<Object> response = ApiResponseDTO.builder()
                                .status("error")
                                .message(ex.getMessage())
                                .timestamp(Instant.now())
                                .path(request.getRequestURI())
                                .data(null)
                                .build();

                return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(response);
        }
}
