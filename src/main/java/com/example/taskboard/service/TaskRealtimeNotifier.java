package com.example.taskboard.service;

import java.time.Instant;

import org.springframework.stereotype.Service;

import com.example.taskboard.model.Task;
import com.example.taskboard.model.TaskEvent;
import com.example.taskboard.websocket.TaskWebSocketHandler;

@Service
public class TaskRealtimeNotifier {

    private final TaskWebSocketHandler taskWebSocketHandler;

    public TaskRealtimeNotifier(TaskWebSocketHandler taskWebSocketHandler) {
        this.taskWebSocketHandler = taskWebSocketHandler;
    }

    public void taskCreated(long userId, Task task) {
        publish(userId, "TASK_CREATED", task);
    }

    public void taskStatusUpdated(long userId, Task task) {
        publish(userId, "TASK_STATUS_UPDATED", task);
    }

    public void taskDeleted(long userId, Task task) {
        publish(userId, "TASK_DELETED", task);
    }

    public void disconnectToken(String token) {
        taskWebSocketHandler.closeSessionsForToken(token);
    }

    private void publish(long userId, String type, Task task) {
        taskWebSocketHandler.sendToUser(
                userId,
                new TaskEvent(type, task, Instant.now().toString()));
    }
}
