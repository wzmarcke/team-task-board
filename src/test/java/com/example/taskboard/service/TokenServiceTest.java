package com.example.taskboard.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

@ExtendWith(MockitoExtension.class)
class TokenServiceTest {

    @Mock
    private StringRedisTemplate redisTemplate;

    @Mock
    private ValueOperations<String, String> valueOperations;

    private TokenService tokenService;

    @BeforeEach
    void setUp() {
        tokenService = new TokenService(redisTemplate);
    }

    @Test
    void createTokenStoresRandomUuidToUserIdMappingForTwelveHours() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);

        String token = tokenService.createToken(7L);

        assertThat(UUID.fromString(token)).hasToString(token);
        verify(valueOperations).set("login:token:" + token, "7", Duration.ofHours(12));
    }

    @Test
    void findUserIdReturnsEmptyWhenTokenIsAbsent() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.get("login:token:expired")).thenReturn(null);

        assertThat(tokenService.findUserId("expired")).isEmpty();
    }

    @Test
    void findUserIdParsesStoredUserIdentifier() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.get("login:token:active")).thenReturn("7");

        assertThat(tokenService.findUserId("active")).contains(7L);
    }

    @Test
    void revokeTokenDeletesRedisKey() {
        tokenService.revokeToken("active");

        verify(redisTemplate).delete("login:token:active");
    }
}
