package com.ishan.security.jwt_auth_service.controller;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.ishan.security.jwt_auth_service.dto.request.ForgotPasswordRequestDTO;
import com.ishan.security.jwt_auth_service.dto.request.ResendEmailRequestDTO;
import com.ishan.security.jwt_auth_service.dto.request.ResetPasswordRequestDTO;
import com.ishan.security.jwt_auth_service.dto.response.ApiResponseDTO;
import com.ishan.security.jwt_auth_service.dto.response.JwtTokensDTO;
import com.ishan.security.jwt_auth_service.dto.response.LoginResponseDTO;
import com.ishan.security.jwt_auth_service.dto.response.RegisterResponseDTO;
import com.ishan.security.jwt_auth_service.dto.user.UserLoginDTO;
import com.ishan.security.jwt_auth_service.dto.user.UserRegisterDTO;
import com.ishan.security.jwt_auth_service.model.PasswordResetToken;
import com.ishan.security.jwt_auth_service.service.AuthService;
import com.ishan.security.jwt_auth_service.service.JwtService;
import com.ishan.security.jwt_auth_service.service.PasswordResetService;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import io.jsonwebtoken.JwtException;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {

        private static final String REFRESH_COOKIE_PATH = "/api/v1/auth";
        private static final String LEGACY_REFRESH_COOKIE_PATH = "/api/v1/auth/refresh";

        private final AuthService authService;
        private final JwtService jwtService;
        private final PasswordResetService passwordResetService;

        @Value("${app.security.cookie.secure:true}")
        private boolean secureCookie;

        @GetMapping("/csrf")
        public ApiResponseDTO<Map<String, String>> csrf(CsrfToken csrfToken, HttpServletRequest request) {
                return ApiResponseDTO.<Map<String, String>>builder()
                                .status("success")
                                .message("CSRF token issued")
                                .path(request.getRequestURI())
                                .data(Map.of("headerName", csrfToken.getHeaderName(), "token", csrfToken.getToken()))
                                .build();
        }

        @PostMapping(value = "/register", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
        public ResponseEntity<ApiResponseDTO<RegisterResponseDTO>> registerUser(
                        @Valid @RequestBody UserRegisterDTO userRegisterDTO,
                        HttpServletRequest request) {

                RegisterResponseDTO createdUser = authService.registerUser(userRegisterDTO.getEmail(),
                                userRegisterDTO.getPassword(), userRegisterDTO.getName());
                ApiResponseDTO<RegisterResponseDTO> apiResponse = ApiResponseDTO.<RegisterResponseDTO>builder()
                                .status("success")
                                .message("User registered successfully! Please verify your email to activate your account.")
                                .data(createdUser)
                                .timestamp(Instant.now())
                                .path(request.getRequestURI())
                                .build();

                return ResponseEntity.status(HttpStatus.CREATED).body(apiResponse);
        }

        @PostMapping(value = "/login", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
        public ResponseEntity<ApiResponseDTO<LoginResponseDTO>> verifyUser(
                        @Valid @RequestBody UserLoginDTO userLoginDTO,
                        HttpServletRequest request) {

                JwtTokensDTO tokens = authService.verifyUser(userLoginDTO.getEmail(), userLoginDTO.getPassword());

                LoginResponseDTO loginResponse = new LoginResponseDTO();
                loginResponse.setAccessToken(tokens.getAccessToken());

                ApiResponseDTO<LoginResponseDTO> apiResponse = ApiResponseDTO.<LoginResponseDTO>builder()
                                .status("success")
                                .message("Login successful")
                                .data(loginResponse)
                                .timestamp(Instant.now())
                                .path(request.getRequestURI())
                                .build();

                return ResponseEntity.ok()
                                .headers(refreshCookieHeaders(tokens.getRefreshToken(), cookieBasePath(request)))
                                .body(apiResponse);
        }

        @GetMapping("/verify-email")
        public ResponseEntity<ApiResponseDTO<Void>> verifyEmail(@RequestParam String token,
                        HttpServletRequest request) {

                authService.verifyEmail(token);

                ApiResponseDTO<Void> apiResponse = ApiResponseDTO.<Void>builder()
                                .status("success")
                                .message("Email verified successfully")
                                .data(null)
                                .timestamp(Instant.now())
                                .path(request.getRequestURI())
                                .build();

                return ResponseEntity.ok(apiResponse);
        }

        @PostMapping("/refresh")
        public ResponseEntity<ApiResponseDTO<LoginResponseDTO>> refreshToken(
                        @CookieValue(name = "refreshToken", required = false) String refreshToken,
                        HttpServletRequest request) {

                if (refreshToken == null || refreshToken.isBlank()) {
                        ApiResponseDTO<LoginResponseDTO> response = ApiResponseDTO.<LoginResponseDTO>builder()
                                        .status("error")
                                        .message("No refresh token found")
                                        .data(null)
                                        .timestamp(Instant.now())
                                        .path(request.getRequestURI())
                                        .build();
                        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
                }

                JwtTokensDTO tokens = authService.getRefreshAccessToken(refreshToken);

                LoginResponseDTO loginResponse = new LoginResponseDTO();
                loginResponse.setAccessToken(tokens.getAccessToken());

                ApiResponseDTO<LoginResponseDTO> apiResponse = ApiResponseDTO.<LoginResponseDTO>builder()
                                .status("success")
                                .message("Access token refreshed successfully")
                                .data(loginResponse)
                                .timestamp(Instant.now())
                                .path(request.getRequestURI())
                                .build();

                return ResponseEntity.ok()
                                .headers(refreshCookieHeaders(tokens.getRefreshToken(), cookieBasePath(request)))
                                .body(apiResponse);
        }

        @PostMapping("/logout")
        public ResponseEntity<ApiResponseDTO<Object>> logout(
                        @CookieValue(name = "refreshToken", required = false) String refreshToken,
                        HttpServletRequest request) {

                if (refreshToken != null && !refreshToken.isBlank()) {
                        try {
                                authService.logout(refreshToken);
                        } catch (JwtException ex) {
                                // An expired or malformed cookie must still be removed from the browser.
                        }
                }

                ApiResponseDTO<Object> apiResponse = ApiResponseDTO.builder()
                                .status("success")
                                .message("Logged out successfully")
                                .data(null)
                                .timestamp(Instant.now())
                                .path(request.getRequestURI())
                                .build();

                return ResponseEntity.ok()
                                .header(HttpHeaders.SET_COOKIE,
                                                refreshCookie("", Duration.ZERO, cookieBasePath(request) + REFRESH_COOKIE_PATH).toString(),
                                                refreshCookie("", Duration.ZERO, cookieBasePath(request) + LEGACY_REFRESH_COOKIE_PATH).toString(),
                                                refreshCookie("", Duration.ZERO, cookieBasePath(request) + "/api/v1/auth/logout").toString())
                                .body(apiResponse);
        }

        private String cookieBasePath(HttpServletRequest request) {
                return request.getContextPath()
                                + (request.getPathInfo() != null ? request.getServletPath() : "");
        }

        private HttpHeaders refreshCookieHeaders(String token, String basePath) {
                HttpHeaders headers = new HttpHeaders();
                headers.add(HttpHeaders.SET_COOKIE, refreshCookie(token,
                                Duration.ofMillis(jwtService.getRefreshTokenDurationMs()), basePath + REFRESH_COOKIE_PATH).toString());
                // Remove the previous, narrower cookie to avoid two refreshToken values.
                headers.add(HttpHeaders.SET_COOKIE,
                                refreshCookie("", Duration.ZERO, basePath + LEGACY_REFRESH_COOKIE_PATH).toString());
                return headers;
        }

        private ResponseCookie refreshCookie(String value, Duration maxAge, String path) {
                return ResponseCookie.from("refreshToken", value)
                                .httpOnly(true)
                                .secure(secureCookie)
                                .path(path)
                                .maxAge(maxAge)
                                .sameSite("Strict")
                                .build();
        }

        @PostMapping("/resend-email")
        public ResponseEntity<ApiResponseDTO<Object>> resendEmail(
                        @Valid @RequestBody ResendEmailRequestDTO resendEmailRequestDTO,
                        HttpServletRequest httpRequest) {

                authService.resendEmail(resendEmailRequestDTO.getEmail());

                ApiResponseDTO<Object> response = ApiResponseDTO.builder()
                                .status("success")
                                .message("Verification email resent successfully")
                                .timestamp(Instant.now())
                                .path(httpRequest.getRequestURI())
                                .data(null)
                                .build();

                return ResponseEntity.ok(response);
        }

        @PostMapping("/forgot-password")
        public ApiResponseDTO<Void> forgotPassword(
                        @RequestBody @Valid ForgotPasswordRequestDTO forgotPasswordRequestDTO,
                        HttpServletRequest httpRequest) {

                passwordResetService.requestPasswordReset(forgotPasswordRequestDTO.getEmail());

                return ApiResponseDTO.<Void>builder()
                                .status("success")
                                .message("If the email exists, a password reset link has been sent.")
                                .path(httpRequest.getRequestURI())
                                .data(null)
                                .build();
        }

        @PostMapping("/reset-password")
        public ApiResponseDTO<Void> resetPassword(
                        @RequestBody @Valid ResetPasswordRequestDTO resetPasswordRequestDTO,
                        HttpServletRequest httpRequest) {

                authService.resetPassword(
                                resetPasswordRequestDTO.getToken(),
                                resetPasswordRequestDTO.getNewPassword());

                return ApiResponseDTO.<Void>builder()
                                .status("success")
                                .message("Password reset successful. You can now log in.")
                                .path(httpRequest.getRequestURI())
                                .data(null)
                                .build();
        }

        @GetMapping("/reset-password/validate")
        public ApiResponseDTO<Map<String, Object>> validateToken(@RequestParam String token,
                        HttpServletRequest httpRequest) {

                PasswordResetToken resetToken = authService.validateToken(token);

                Map<String, Object> data = Map.of(
                                "expiresAt", resetToken.getExpiresAt(),
                                "used", resetToken.isUsed());

                return ApiResponseDTO.<Map<String, Object>>builder()
                                .status("success")
                                .message("Token is valid")
                                .path(httpRequest.getRequestURI())
                                .data(data)
                                .build();
        }
}
