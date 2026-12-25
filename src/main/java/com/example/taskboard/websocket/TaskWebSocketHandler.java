package com.example.taskboard.websocket;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import com.example.taskboard.model.TaskEvent;

import tools.jackson.databind.ObjectMapper;

@Component
public class TaskWebSocketHandler extends TextWebSocketHandler {

    private static final Logger log = LoggerFactory.getLogger(TaskWebSocketHandler.class);

    private final ObjectMapper objectMapper;
    private final Map<Long, Set<WebSocketSession>> sessionsByUserId = new ConcurrentHashMap<>();

    public TaskWebSocketHandler(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) throws Exception {
        Object userIdValue = session.getAttributes()
                .get(WebSocketAuthInterceptor.USER_ID_ATTRIBUTE);
        if (!(userIdValue instanceof Long userId)) {
            session.close(CloseStatus.POLICY_VIOLATION.withReason("Unauthorized"));
            return;
        }

        sessionsByUserId.computeIfAbsent(userId, ignored -> ConcurrentHashMap.newKeySet())
                .add(session);
        log.info("WebSocket connected: userId={}, sessionId={}", userId, session.getId());
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        Long userId = removeSession(session);
        if (userId != null) {
            log.info("WebSocket closed: userId={}, sessionId={}, status={}",
                    userId, session.getId(), status);
        }
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable exception) {
        Long userId = removeSession(session);
        log.warn("WebSocket transport error: userId={}, sessionId={}, message={}",
                userId, session.getId(), exception.getMessage());
        closeSafely(session, CloseStatus.SERVER_ERROR);
    }

    public void sendToUser(long userId, TaskEvent event) {
        Set<WebSocketSession> sessions = sessionsByUserId.get(userId);
        if (sessions == null || sessions.isEmpty()) {
            return;
        }

        String payload = toJson(event);
        if (payload == null) {
            return;
        }

        for (WebSocketSession session : List.copyOf(sessions)) {
            send(session, payload);
        }
    }

    public void closeSessionsForToken(String token) {
        for (Set<WebSocketSession> sessions : sessionsByUserId.values()) {
            for (WebSocketSession session : List.copyOf(sessions)) {
                Object sessionToken = session.getAttributes()
                        .get(WebSocketAuthInterceptor.TOKEN_ATTRIBUTE);
                if (token.equals(sessionToken)) {
                    closeSafely(session,
                            CloseStatus.POLICY_VIOLATION.withReason("Logged out"));
                }
            }
        }
    }

    private void send(WebSocketSession session, String payload) {
        try {
            synchronized (session) {
                if (session.isOpen()) {
                    session.sendMessage(new TextMessage(payload));
                }
            }
        } catch (IOException | RuntimeException exception) {
            Long userId = removeSession(session);
            log.warn("WebSocket send failed: userId={}, sessionId={}, message={}",
                    userId, session.getId(), exception.getMessage());
            closeSafely(session, CloseStatus.SERVER_ERROR);
        }
    }

    private String toJson(TaskEvent event) {
        try {
            return objectMapper.writeValueAsString(event);
        } catch (RuntimeException exception) {
            log.error("Failed to serialize task event: type={}", event.type(), exception);
            return null;
        }
    }

    private Long removeSession(WebSocketSession session) {
        Object userIdValue = session.getAttributes()
                .get(WebSocketAuthInterceptor.USER_ID_ATTRIBUTE);
        if (!(userIdValue instanceof Long userId)) {
            return null;
        }

        sessionsByUserId.computeIfPresent(userId, (id, sessions) -> {
            sessions.remove(session);
            return sessions.isEmpty() ? null : sessions;
        });
        return userId;
    }

    private void closeSafely(WebSocketSession session, CloseStatus status) {
        try {
            synchronized (session) {
                if (session.isOpen()) {
                    session.close(status);
                }
            }
        } catch (IOException | RuntimeException exception) {
            log.debug("Ignoring WebSocket close error: sessionId={}, message={}",
                    session.getId(), exception.getMessage());
        } finally {
            removeSession(session);
        }
    }
}
