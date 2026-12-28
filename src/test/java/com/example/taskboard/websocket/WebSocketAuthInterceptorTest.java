package com.example.taskboard.websocket;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.net.URI;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import com.example.taskboard.service.TokenService;

@ExtendWith(MockitoExtension.class)
class WebSocketAuthInterceptorTest {

    @Mock
    private TokenService tokenService;

    private final WebSocketHandler webSocketHandler = new TextWebSocketHandler();
    private WebSocketAuthInterceptor interceptor;

    @BeforeEach
    void setUp() {
        interceptor = new WebSocketAuthInterceptor(tokenService);
    }

    @Test
    void authorizationHeaderTakesPrecedenceAndStoresSessionIdentity() {
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.AUTHORIZATION, "Bearer header-token");
        ServerHttpRequest request = mock(ServerHttpRequest.class);
        when(request.getHeaders()).thenReturn(headers);
        when(tokenService.findUserId("header-token")).thenReturn(Optional.of(7L));
        Map<String, Object> attributes = new HashMap<>();

        boolean accepted = interceptor.beforeHandshake(
                request, mock(ServerHttpResponse.class), webSocketHandler, attributes);

        assertThat(accepted).isTrue();
        assertThat(attributes)
                .containsEntry(WebSocketAuthInterceptor.USER_ID_ATTRIBUTE, 7L)
                .containsEntry(WebSocketAuthInterceptor.TOKEN_ATTRIBUTE, "header-token");
        verify(tokenService, never()).findUserId("query-token");
    }

    @Test
    void queryParameterTokenIsAcceptedForBrowserTestPage() {
        ServerHttpRequest request = requestWithQuery("/ws/tasks?token=query-token");
        when(tokenService.findUserId("query-token")).thenReturn(Optional.of(9L));
        Map<String, Object> attributes = new HashMap<>();

        boolean accepted = interceptor.beforeHandshake(
                request, mock(ServerHttpResponse.class), webSocketHandler, attributes);

        assertThat(accepted).isTrue();
        assertThat(attributes)
                .containsEntry(WebSocketAuthInterceptor.USER_ID_ATTRIBUTE, 9L)
                .containsEntry(WebSocketAuthInterceptor.TOKEN_ATTRIBUTE, "query-token");
    }

    @Test
    void missingTokenIsRejectedDuringHandshake() {
        ServerHttpResponse response = mock(ServerHttpResponse.class);
        Map<String, Object> attributes = new HashMap<>();

        boolean accepted = interceptor.beforeHandshake(
                requestWithQuery("/ws/tasks"), response, webSocketHandler, attributes);

        assertThat(accepted).isFalse();
        assertThat(attributes).isEmpty();
        verify(response).setStatusCode(HttpStatus.UNAUTHORIZED);
        verifyNoInteractions(tokenService);
    }

    @Test
    void invalidTokenIsRejectedDuringHandshake() {
        ServerHttpResponse response = mock(ServerHttpResponse.class);
        when(tokenService.findUserId("stale")).thenReturn(Optional.empty());

        boolean accepted = interceptor.beforeHandshake(
                requestWithQuery("/ws/tasks?token=stale"), response, webSocketHandler, new HashMap<>());

        assertThat(accepted).isFalse();
        verify(response).setStatusCode(HttpStatus.UNAUTHORIZED);
    }

    private ServerHttpRequest requestWithQuery(String uri) {
        ServerHttpRequest request = mock(ServerHttpRequest.class);
        when(request.getHeaders()).thenReturn(new HttpHeaders());
        when(request.getURI()).thenReturn(URI.create(uri));
        return request;
    }
}
