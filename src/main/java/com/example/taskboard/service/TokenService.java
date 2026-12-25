package com.example.taskboard.service;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

@Service
public class TokenService {

    private static final Duration TOKEN_TTL = Duration.ofHours(12);
    private static final String KEY_PREFIX = "login:token:";

    private final StringRedisTemplate redisTemplate;

    public TokenService(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    public String createToken(long userId) {
        String token = UUID.randomUUID().toString();
        redisTemplate.opsForValue().set(KEY_PREFIX + token, String.valueOf(userId), TOKEN_TTL);
        return token;
    }

    public Optional<Long> findUserId(String token) {
        String value = redisTemplate.opsForValue().get(KEY_PREFIX + token);
        if (value == null) {
            return Optional.empty();
        }
        return Optional.of(Long.valueOf(value));
    }

    public void revokeToken(String token) {
        redisTemplate.delete(KEY_PREFIX + token);
    }

    public long getExpiresInSeconds() {
        return TOKEN_TTL.toSeconds();
    }
}
