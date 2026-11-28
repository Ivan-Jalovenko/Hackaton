package com.ishan.security.jwt_auth_service.exception;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.InternalAuthenticationServiceException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.ishan.security.jwt_auth_service.dto.user.UserRegisterDTO;

import jakarta.validation.Valid;

class GlobalExceptionHandlerTest {
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new TestController())
                .setControllerAdvice(new GlobalExceptionHandler()).build();
    }

    @Test
    void malformedJsonIsBadRequestWithoutReflectingInput() throws Exception {
        mvc.perform(post("/test/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"secret-value\","))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value("error"))
                .andExpect(content().string(not(containsString("secret-value"))));
    }

    @Test
    void beanValidationStaysBadRequestAndNamesInvalidFields() throws Exception {
        mvc.perform(post("/test/register").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("email:")))
                .andExpect(jsonPath("$.message", containsString("password:")));
    }

    @Test
    void missingQueryParameterIsBadRequest() throws Exception {
        mvc.perform(get("/test/query"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.path").value("/test/query"));
    }

    @Test
    void unsupportedMethodPreservesAllowHeader() throws Exception {
        mvc.perform(get("/test/register"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(header().string(HttpHeaders.ALLOW, containsString("POST")));
    }

    @Test
    void unsupportedMediaTypeIsNotServerError() throws Exception {
        mvc.perform(post("/test/register").contentType(MediaType.TEXT_PLAIN).content("text"))
                .andExpect(status().isUnsupportedMediaType());
    }

    @Test
    void emailFailureDoesNotExposeProviderDetails() throws Exception {
        mvc.perform(get("/test/email"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(content().string(not(containsString("smtp.internal"))));
    }

    @Test
    void serverStateFailureIsNotMisreportedOrExposed() throws Exception {
        mvc.perform(get("/test/state"))
                .andExpect(status().isInternalServerError())
                .andExpect(header().exists("X-Correlation-Id"))
                .andExpect(jsonPath("$.message").value("Internal server error"));
    }

    @Test
    void authenticationStateDoesNotBecomeServerErrorOrRevealUserStatus() throws Exception {
        mvc.perform(get("/test/disabled"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().string(not(containsString("disabled-account"))));
    }

    @Test
    void authenticationInfrastructureFailureRemainsServerError() throws Exception {
        mvc.perform(get("/test/auth-service"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.message").value("Internal server error"));
    }

    @RestController
    static class TestController {
        @PostMapping(value = "/test/register", consumes = MediaType.APPLICATION_JSON_VALUE)
        String register(@Valid @RequestBody UserRegisterDTO dto) {
            return "ok";
        }

        @GetMapping("/test/query")
        String query(@RequestParam String token) {
            return "ok";
        }

        @GetMapping("/test/email")
        String email() {
            throw new EmailSendingException("smtp.internal: credentials rejected");
        }

        @GetMapping("/test/state")
        String state() {
            throw new IllegalStateException("Internal sensitive state");
        }

        @GetMapping("/test/disabled")
        String disabled() {
            throw new DisabledException("disabled-account");
        }

        @GetMapping("/test/auth-service")
        String authenticationService() {
            throw new InternalAuthenticationServiceException("Database connection failed");
        }
    }
}
