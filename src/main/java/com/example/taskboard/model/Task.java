package com.example.taskboard.model;

public record Task(Long id, Long userId, String title, String priority, String status) {
}
