package com.ishan.security.jwt_auth_service.filter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.io.IOException;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

import com.ishan.security.jwt_auth_service.service.CustomUserDetailsService;
import com.ishan.security.jwt_auth_service.service.JwtService;

import io.jsonwebtoken.MalformedJwtException;
import jakarta.servlet.FilterChain;

class JwtAuthenticationFilterTest {

    private final JwtService jwtService = mock(JwtService.class);
    private final CustomUserDetailsService users = mock(CustomUserDetailsService.class);
    private final JwtAuthenticationFilter filter = new JwtAuthenticationFilter(jwtService, users);
    private final FilterChain chain = mock(FilterChain.class);
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final UserDetails user = User.withUsername("user@example.com").password("unused").roles("USER").build();

    @BeforeEach
    void setUp() {
        SecurityContextHolder.clearContext();
        request.addHeader("Authorization", "Bearer test-token");
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void malformedBearerContinuesWithoutAuthentication() throws Exception {
        when(jwtService.extractUsername("test-token")).thenThrow(new MalformedJwtException("invalid"));

        filter.doFilter(request, response, chain);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        verify(chain).doFilter(request, response);
        verifyNoInteractions(users);
    }

    @Test
    void emptyBearerContinuesWithoutAuthentication() throws Exception {
        request.removeHeader("Authorization");
        request.addHeader("Authorization", "Bearer ");
        when(jwtService.extractUsername("")).thenThrow(new IllegalArgumentException("empty"));

        filter.doFilter(request, response, chain);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        verify(chain).doFilter(request, response);
    }

    @Test
    void deletedUserContinuesWithoutAuthentication() throws Exception {
        when(jwtService.extractUsername("test-token")).thenReturn(user.getUsername());
        when(users.loadUserByUsername(user.getUsername())).thenThrow(new UsernameNotFoundException("deleted"));

        filter.doFilter(request, response, chain);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        verify(chain).doFilter(request, response);
    }

    @Test
    void rejectedTokenDoesNotAuthenticate() throws Exception {
        when(jwtService.extractUsername("test-token")).thenReturn(user.getUsername());
        when(users.loadUserByUsername(user.getUsername())).thenReturn(user);
        when(jwtService.validateAccessToken("test-token", user)).thenReturn(false);

        filter.doFilter(request, response, chain);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        verify(chain).doFilter(request, response);
    }

    @Test
    void validTokenAuthenticates() throws Exception {
        when(jwtService.extractUsername("test-token")).thenReturn(user.getUsername());
        when(users.loadUserByUsername(user.getUsername())).thenReturn(user);
        when(jwtService.validateAccessToken("test-token", user)).thenReturn(true);

        filter.doFilter(request, response, chain);

        assertThat(SecurityContextHolder.getContext().getAuthentication().getPrincipal()).isSameAs(user);
        verify(chain).doFilter(request, response);
    }

    @Test
    void existingAuthenticationIsPreserved() throws Exception {
        var authentication = new UsernamePasswordAuthenticationToken(user, null, user.getAuthorities());
        SecurityContextHolder.getContext().setAuthentication(authentication);

        filter.doFilter(request, response, chain);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isSameAs(authentication);
        verifyNoInteractions(jwtService, users);
        verify(chain).doFilter(request, response);
    }

    @Test
    void doesNotSwallowDownstreamErrors() throws Exception {
        request.removeHeader("Authorization");
        doThrow(new IOException("downstream failed")).when(chain).doFilter(any(), any());

        assertThatThrownBy(() -> filter.doFilter(request, response, chain))
                .isInstanceOf(IOException.class).hasMessage("downstream failed");
    }
}
