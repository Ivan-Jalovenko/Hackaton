package com.ishan.security.jwt_auth_service.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ishan.security.jwt_auth_service.config.SecurityConfig;
import com.ishan.security.jwt_auth_service.dto.response.JwtTokensDTO;
import com.ishan.security.jwt_auth_service.dto.response.RegisterResponseDTO;
import com.ishan.security.jwt_auth_service.filter.JwtAuthenticationFilter;
import com.ishan.security.jwt_auth_service.service.AuthService;
import com.ishan.security.jwt_auth_service.service.CustomUserDetailsService;
import com.ishan.security.jwt_auth_service.service.JwtService;
import com.ishan.security.jwt_auth_service.service.PasswordResetService;

import jakarta.servlet.http.Cookie;

@WebMvcTest(AuthController.class)
@Import({SecurityConfig.class, JwtAuthenticationFilter.class})
class AuthControllerSecurityTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @MockitoBean AuthService authService;
    @MockitoBean JwtService jwtService;
    @MockitoBean PasswordResetService passwordResetService;
    @MockitoBean CustomUserDetailsService userDetailsService;

    @Test
    void frontendAssetsAndEmailLinkRoutesArePublic() throws Exception {
        // The static page is served by the classpath resource; the SPA routes are unmapped in
        // this slice. Either way the request must reach the chain anonymously, never a 401/403.
        mvc.perform(get("/index.html")).andExpect(status().isOk());
        for (String path : List.of("/app.js", "/styles.css", "/reset-password")) {
            int status = mvc.perform(get(path)).andReturn().getResponse().getStatus();
            assertThat(status).as(path).isNotIn(401, 403);
        }
    }

    @Test
    void registrationRemainsPublicAndReturnsCreated() throws Exception {
        when(authService.registerUser(anyString(), anyString(), anyString()))
                .thenReturn(new RegisterResponseDTO("user@example.com", "User"));
        mvc.perform(post("/api/v1/auth/register").contentType("application/json")
                        .content("""
                                {"email":"user@example.com","name":"User","password":"Strong!Pass123"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.email").value("user@example.com"))
                .andExpect(jsonPath("$.data.password").doesNotExist());
    }

    @Test
    void loginIssuesCookieSharedByRefreshAndLogout() throws Exception {
        when(authService.verifyUser("user@example.com", "Strong!Pass123"))
                .thenReturn(new JwtTokensDTO("access", "refresh"));
        when(jwtService.getRefreshTokenDurationMs()).thenReturn(604800000L);
        MvcResult result = mvc.perform(post("/api/v1/auth/login").contentType("application/json")
                        .content("""
                                {"email":"user@example.com","password":"Strong!Pass123"}
                                """))
                .andExpect(status().isOk()).andReturn();
        List<String> cookies = result.getResponse().getHeaders(HttpHeaders.SET_COOKIE);
        assertThat(cookies).anySatisfy(cookie -> assertThat(cookie)
                .startsWith("refreshToken=refresh;").contains("Path=/api/v1/auth;", "HttpOnly", "Secure", "SameSite=Strict"));
        assertThat(cookies).anySatisfy(cookie -> assertThat(cookie)
                .contains("Path=/api/v1/auth/refresh;", "Max-Age=0"));
    }

    @Test
    void browserCanFetchCsrfAndLogoutWithTheReturnedHeader() throws Exception {
        MvcResult csrf = mvc.perform(get("/api/v1/auth/csrf"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.token").isString()).andReturn();
        String token = mapper.readTree(csrf.getResponse().getContentAsString()).at("/data/token").asText();
        Cookie csrfCookie = csrf.getResponse().getCookie("XSRF-TOKEN");
        assertThat(csrfCookie).isNotNull();
        MvcResult logout = mvc.perform(post("/api/v1/auth/logout")
                        .servletPath("/api/v1/auth/logout")
                        .cookie(csrfCookie, new Cookie("refreshToken", "session-token"))
                        .header("X-XSRF-TOKEN", token))
                .andExpect(status().isOk()).andReturn();
        verify(authService).logout("session-token");
        assertThat(logout.getResponse().getHeaders(HttpHeaders.SET_COOKIE)).anySatisfy(cookie ->
                assertThat(cookie).startsWith("refreshToken=;").contains("Path=/api/v1/auth;", "Max-Age=0"));
    }

    @Test
    void cookieAuthenticatedOperationsRejectMissingCsrfEvenWithContextPath() throws Exception {
        mvc.perform(post("/api/v1/auth/refresh").servletPath("/api/v1/auth/refresh")
                        .cookie(new Cookie("refreshToken", "stolen")))
                .andExpect(status().isForbidden());
        mvc.perform(post("/business/api/v1/auth/logout").contextPath("/business")
                        .servletPath("/api/v1/auth/logout").cookie(new Cookie("refreshToken", "stolen")))
                .andExpect(status().isForbidden());
        verifyNoInteractions(authService);
    }

    @Test
    void refreshAcceptsCsrfHeaderAndRotatesCookie() throws Exception {
        when(authService.getRefreshAccessToken("old-token"))
                .thenReturn(new JwtTokensDTO("new-access", "new-refresh"));
        when(jwtService.getRefreshTokenDurationMs()).thenReturn(604800000L);
        MvcResult csrf = mvc.perform(get("/api/v1/auth/csrf")).andReturn();
        String token = mapper.readTree(csrf.getResponse().getContentAsString()).at("/data/token").asText();
        MvcResult result = mvc.perform(post("/api/v1/auth/refresh").servletPath("/api/v1/auth/refresh")
                        .cookie(csrf.getResponse().getCookie("XSRF-TOKEN"), new Cookie("refreshToken", "old-token"))
                        .header("X-XSRF-TOKEN", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.accessToken").value("new-access")).andReturn();
        assertThat(result.getResponse().getHeaders(HttpHeaders.SET_COOKIE)).anySatisfy(cookie ->
                assertThat(cookie).startsWith("refreshToken=new-refresh;").contains("Path=/api/v1/auth;"));
    }

    @Test
    void protectedResourceRejectsMalformedBearerWithUnauthorized() throws Exception {
        when(jwtService.extractUsername("broken")).thenThrow(new io.jsonwebtoken.MalformedJwtException("bad token"));
        mvc.perform(get("/api/v1/health-check").header(HttpHeaders.AUTHORIZATION, "Bearer broken"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void cookiePathsIncludeDeploymentContextForLoginAndLogout() throws Exception {
        when(authService.verifyUser("user@example.com", "Strong!Pass123"))
                .thenReturn(new JwtTokensDTO("access", "refresh"));
        when(jwtService.getRefreshTokenDurationMs()).thenReturn(604800000L);
        MvcResult login = mvc.perform(post("/business/api/v1/auth/login").contextPath("/business")
                        .servletPath("/api/v1/auth/login").contentType("application/json")
                        .content("""
                                {"email":"user@example.com","password":"Strong!Pass123"}
                                """))
                .andExpect(status().isOk()).andReturn();
        assertThat(login.getResponse().getHeaders(HttpHeaders.SET_COOKIE)).anySatisfy(cookie ->
                assertThat(cookie).startsWith("refreshToken=refresh;").contains("Path=/business/api/v1/auth;"));

        MvcResult csrf = mvc.perform(get("/business/api/v1/auth/csrf").contextPath("/business")
                        .servletPath("/api/v1/auth/csrf"))
                .andExpect(status().isOk()).andReturn();
        Cookie csrfCookie = csrf.getResponse().getCookie("XSRF-TOKEN");
        assertThat(csrfCookie.getPath()).isEqualTo("/business");
        String token = mapper.readTree(csrf.getResponse().getContentAsString()).at("/data/token").asText();
        MvcResult logout = mvc.perform(post("/business/api/v1/auth/logout").contextPath("/business")
                        .servletPath("/api/v1/auth/logout").cookie(csrfCookie, new Cookie("refreshToken", "refresh"))
                        .header("X-XSRF-TOKEN", token))
                .andExpect(status().isOk()).andReturn();
        assertThat(logout.getResponse().getHeaders(HttpHeaders.SET_COOKIE)).anySatisfy(cookie ->
                assertThat(cookie).startsWith("refreshToken=;").contains("Path=/business/api/v1/auth;", "Max-Age=0"));
    }

    @Test
    void invalidRefreshCookieCanStillBeClearedOnLogout() throws Exception {
        doThrow(new io.jsonwebtoken.MalformedJwtException("bad cookie")).when(authService).logout("broken");
        MvcResult csrf = mvc.perform(get("/api/v1/auth/csrf")).andReturn();
        String token = mapper.readTree(csrf.getResponse().getContentAsString()).at("/data/token").asText();
        MvcResult result = mvc.perform(post("/api/v1/auth/logout").servletPath("/api/v1/auth/logout")
                        .cookie(csrf.getResponse().getCookie("XSRF-TOKEN"), new Cookie("refreshToken", "broken"))
                        .header("X-XSRF-TOKEN", token))
                .andExpect(status().isOk()).andReturn();
        assertThat(result.getResponse().getHeaders(HttpHeaders.SET_COOKIE)).anySatisfy(cookie ->
                assertThat(cookie).contains("Path=/api/v1/auth;", "Max-Age=0"));
    }

    @Test
    void servletPrefixCannotBypassCsrf() throws Exception {
        mvc.perform(post("/gateway/api/v1/auth/refresh").servletPath("/gateway").pathInfo("/api/v1/auth/refresh")
                        .cookie(new Cookie("refreshToken", "stolen")))
                .andExpect(status().isForbidden());
        verifyNoInteractions(authService);
    }

    @Test
    void loginCookieIncludesServletPrefix() throws Exception {
        when(authService.verifyUser("user@example.com", "Strong!Pass123"))
                .thenReturn(new JwtTokensDTO("access", "refresh"));
        when(jwtService.getRefreshTokenDurationMs()).thenReturn(604800000L);
        MvcResult result = mvc.perform(post("/business/gateway/api/v1/auth/login").contextPath("/business")
                        .servletPath("/gateway").pathInfo("/api/v1/auth/login").contentType("application/json")
                        .content("""
                                {"email":"user@example.com","password":"Strong!Pass123"}
                                """))
                .andExpect(status().isOk()).andReturn();
        assertThat(result.getResponse().getHeaders(HttpHeaders.SET_COOKIE)).anySatisfy(cookie ->
                assertThat(cookie).startsWith("refreshToken=refresh;").contains("Path=/business/gateway/api/v1/auth;"));
    }
}
