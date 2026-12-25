package com.example.taskboard.service;

import java.time.Duration;
import java.util.Map;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import com.example.taskboard.model.TaskStats;
import com.example.taskboard.repository.TaskRepository;

@Service
public class TaskStatsService {

    private static final Duration CACHE_TTL = Duration.ofSeconds(60);
    private static final String KEY_PREFIX = "task:stats:";

    private final TaskRepository taskRepository;
    private final StringRedisTemplate redisTemplate;

    public TaskStatsService(
            TaskRepository taskRepository,
            StringRedisTemplate redisTemplate) {
        this.taskRepository = taskRepository;
        this.redisTemplate = redisTemplate;
    }

    public TaskStats getStats(long userId) {
        String key = KEY_PREFIX + userId;
        Map<Object, Object> cached = redisTemplate.opsForHash().entries(key);
        if (cached.size() == 4) {
            return new TaskStats(
                    Long.parseLong(cached.get("total").toString()),
                    Long.parseLong(cached.get("todo").toString()),
                    Long.parseLong(cached.get("doing").toString()),
                    Long.parseLong(cached.get("done").toString()));
        }

        TaskStats stats = taskRepository.countByStatus(userId);
        redisTemplate.opsForHash().putAll(key, Map.of(
                "total", String.valueOf(stats.total()),
                "todo", String.valueOf(stats.todo()),
                "doing", String.valueOf(stats.doing()),
                "done", String.valueOf(stats.done())));
        redisTemplate.expire(key, CACHE_TTL);
        return stats;
    }

    public void evict(long userId) {
        redisTemplate.delete(KEY_PREFIX + userId);
    }
}
