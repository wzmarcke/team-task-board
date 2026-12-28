package com.example.taskboard.websocket;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

import com.example.taskboard.model.Task;
import com.example.taskboard.model.TaskEvent;

import tools.jackson.databind.ObjectMapper;

@ExtendWith(MockitoExtension.class)
class TaskWebSocketHandlerTest {

    @Mock
    private ObjectMapper objectMapper;

    private TaskWebSocketHandler handler;

    @BeforeEach
    void setUp() {
        handler = new TaskWebSocketHandler(objectMapper);
    }

    @Test
    void eventIsSentToEverySessionOfTargetUserAndNoOtherUser() throws Exception {
        WebSocketSession aliceLaptop = session(7L, "token-a", "session-a1");
        WebSocketSession alicePhone = session(7L, "token-b", "session-a2");
        WebSocketSession bob = session(8L, "token-c", "session-b1");
        handler.afterConnectionEstablished(aliceLaptop);
        handler.afterConnectionEstablished(alicePhone);
        handler.afterConnectionEstablished(bob);
        when(objectMapper.writeValueAsString(any(TaskEvent.class))).thenReturn("{\"type\":\"TASK_CREATED\"}");

        handler.sendToUser(7L, event("TASK_CREATED"));

        assertThat(sentPayload(aliceLaptop)).isEqualTo("{\"type\":\"TASK_CREATED\"}");
        assertThat(sentPayload(alicePhone)).isEqualTo("{\"type\":\"TASK_CREATED\"}");
        verify(bob, never()).sendMessage(any(TextMessage.class));
    }

    @Test
    void logoutClosesOnlySessionsAuthenticatedWithThatToken() throws Exception {
        WebSocketSession loggedOutTab = session(7L, "token-to-revoke", "session-a1");
        WebSocketSession otherDevice = session(7L, "other-token", "session-a2");
        handler.afterConnectionEstablished(loggedOutTab);
        handler.afterConnectionEstablished(otherDevice);

        handler.closeSessionsForToken("token-to-revoke");

        verify(loggedOutTab).close(org.mockito.ArgumentMatchers.argThat(status ->
                status.getCode() == CloseStatus.POLICY_VIOLATION.getCode()
                        && "Logged out".equals(status.getReason())));
        verify(otherDevice, never()).close(any(CloseStatus.class));
    }

    @Test
    void failedSendRemovesSessionAndClosesItSafely() throws Exception {
        WebSocketSession broken = session(7L, "token-a", "session-a1");
        handler.afterConnectionEstablished(broken);
        when(objectMapper.writeValueAsString(any(TaskEvent.class))).thenReturn("payload");
        doThrow(new IOException("broken pipe")).when(broken).sendMessage(any(TextMessage.class));

        handler.sendToUser(7L, event("TASK_DELETED"));
        handler.sendToUser(7L, event("TASK_DELETED"));

        verify(broken, times(1)).sendMessage(any(TextMessage.class));
        verify(broken).close(org.mockito.ArgumentMatchers.argThat(status ->
                status.getCode() == CloseStatus.SERVER_ERROR.getCode()));
    }

    @Test
    void eventForOfflineUserIsIgnored() throws Exception {
        handler.sendToUser(7L, event("TASK_CREATED"));

        verifyNoInteractions(objectMapper);
    }

    private WebSocketSession session(long userId, String token, String sessionId) {
        WebSocketSession session = mock(WebSocketSession.class);
        Map<String, Object> attributes = new HashMap<>();
        attributes.put(WebSocketAuthInterceptor.USER_ID_ATTRIBUTE, userId);
        attributes.put(WebSocketAuthInterceptor.TOKEN_ATTRIBUTE, token);
        lenient().when(session.getAttributes()).thenReturn(attributes);
        lenient().when(session.getId()).thenReturn(sessionId);
        lenient().when(session.isOpen()).thenReturn(true);
        return session;
    }

    private String sentPayload(WebSocketSession session) throws IOException {
        ArgumentCaptor<TextMessage> messageCaptor = ArgumentCaptor.forClass(TextMessage.class);
        verify(session).sendMessage(messageCaptor.capture());
        return messageCaptor.getValue().getPayload();
    }

    private TaskEvent event(String type) {
        Task task = new Task(41L, 7L, "写测试", "NORMAL", "TODO");
        return new TaskEvent(type, task, "2026-12-28T12:00:00Z");
    }
}
