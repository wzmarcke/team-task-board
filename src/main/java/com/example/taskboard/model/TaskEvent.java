package com.example.taskboard.model;

public record TaskEvent(String type, Task task, String occurredAt) {
}
