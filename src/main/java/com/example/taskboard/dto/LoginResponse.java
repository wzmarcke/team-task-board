package com.example.taskboard.dto;

import com.example.taskboard.model.User;

public record LoginResponse(
        String token,
        String tokenType,
        long expiresInSeconds,
        User user) {
}
