package com.example.taskboard.interceptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.server.ResponseStatusException;

import com.example.taskboard.service.TokenService;

@ExtendWith(MockitoExtension.class)
class AuthInterceptorTest {

    @Mock
    private TokenService tokenService;

    private AuthInterceptor authInterceptor;

    @BeforeEach
    void setUp() {
        authInterceptor = new AuthInterceptor(tokenService);
    }

    @Test
    void validBearerTokenExposesVerifiedIdentityToController() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/tasks");
        request.addHeader(HttpHeaders.AUTHORIZATION, "Bearer   token-1  ");
        when(tokenService.findUserId("token-1")).thenReturn(Optional.of(7L));

        boolean allowed = authInterceptor.preHandle(
                request, new MockHttpServletResponse(), new Object());

        assertThat(allowed).isTrue();
        assertThat(request.getAttribute("currentUserId")).isEqualTo(7L);
        assertThat(request.getAttribute("currentToken")).isEqualTo("token-1");
    }

    @Test
    void missingAuthorizationHeaderIsRejectedBeforeReachingController() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/tasks");

        assertThatThrownBy(() -> authInterceptor.preHandle(
                request, new MockHttpServletResponse(), new Object()))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        exception -> assertThat(exception.getStatusCode())
                                .isEqualTo(HttpStatus.UNAUTHORIZED));
        verifyNoInteractions(tokenService);
    }

    @Test
    void revokedOrExpiredTokenIsRejected() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/tasks");
        request.addHeader(HttpHeaders.AUTHORIZATION, "Bearer stale-token");
        when(tokenService.findUserId("stale-token")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> authInterceptor.preHandle(
                request, new MockHttpServletResponse(), new Object()))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        exception -> assertThat(exception.getStatusCode())
                                .isEqualTo(HttpStatus.UNAUTHORIZED));
        assertThat(request.getAttribute("currentUserId")).isNull();
    }
}
