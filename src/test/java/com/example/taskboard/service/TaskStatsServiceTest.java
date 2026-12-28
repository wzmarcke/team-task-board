package com.example.taskboard.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.HashOperations;
import org.springframework.data.redis.core.StringRedisTemplate;

import com.example.taskboard.model.TaskStats;
import com.example.taskboard.repository.TaskRepository;

@ExtendWith(MockitoExtension.class)
class TaskStatsServiceTest {

    private static final String CACHE_KEY = "task:stats:7";

    @Mock
    private TaskRepository taskRepository;

    @Mock
    private StringRedisTemplate redisTemplate;

    @Mock
    private HashOperations<String, Object, Object> hashOperations;

    private TaskStatsService taskStatsService;

    @BeforeEach
    void setUp() {
        taskStatsService = new TaskStatsService(taskRepository, redisTemplate);
    }

    @Test
    void cacheHitReturnsRedisValuesWithoutQueryingDatabase() {
        when(redisTemplate.opsForHash()).thenReturn(hashOperations);
        Map<Object, Object> cached = Map.of(
                "total", "5",
                "todo", "2",
                "doing", "2",
                "done", "1");
        when(hashOperations.entries(CACHE_KEY)).thenReturn(cached);

        TaskStats stats = taskStatsService.getStats(7L);

        assertThat(stats).isEqualTo(new TaskStats(5L, 2L, 2L, 1L));
        verifyNoInteractions(taskRepository);
        verify(hashOperations, never()).putAll(CACHE_KEY, cached);
        verify(redisTemplate, never()).expire(CACHE_KEY, Duration.ofSeconds(60));
    }

    @Test
    void cacheMissLoadsDatabaseThenWritesHashWithSixtySecondTtl() {
        when(redisTemplate.opsForHash()).thenReturn(hashOperations);
        when(hashOperations.entries(CACHE_KEY)).thenReturn(Map.of());
        when(taskRepository.countByStatus(7L)).thenReturn(new TaskStats(3L, 1L, 1L, 1L));

        TaskStats stats = taskStatsService.getStats(7L);

        assertThat(stats).isEqualTo(new TaskStats(3L, 1L, 1L, 1L));
        Map<Object, Object> expected = Map.of(
                "total", "3",
                "todo", "1",
                "doing", "1",
                "done", "1");
        verify(hashOperations).putAll(CACHE_KEY, expected);
        verify(redisTemplate).expire(CACHE_KEY, Duration.ofSeconds(60));
    }

    @Test
    void evictDeletesOnlyCurrentUsersStatsKey() {
        taskStatsService.evict(7L);

        verify(redisTemplate).delete(CACHE_KEY);
        verifyNoInteractions(taskRepository);
    }
}
