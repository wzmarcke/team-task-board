package com.example.taskboard.controller;

import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import com.example.taskboard.dto.CreateTaskRequest;
import com.example.taskboard.dto.UpdateTaskStatusRequest;
import com.example.taskboard.model.Task;
import com.example.taskboard.model.TaskStats;
import com.example.taskboard.repository.TaskRepository;
import com.example.taskboard.service.TaskRealtimeNotifier;
import com.example.taskboard.service.TaskStatsService;

@RestController
@RequestMapping("/api/tasks")
public class TaskController {

    private static final Set<String> ALLOWED_STATUSES =
            Set.of("TODO", "DOING", "DONE");
    private static final int MAX_TITLE_LENGTH = 200;

    private final TaskRepository taskRepository;
    private final TaskStatsService taskStatsService;
    private final TaskRealtimeNotifier taskRealtimeNotifier;

    public TaskController(
            TaskRepository taskRepository,
            TaskStatsService taskStatsService,
            TaskRealtimeNotifier taskRealtimeNotifier) {
        this.taskRepository = taskRepository;
        this.taskStatsService = taskStatsService;
        this.taskRealtimeNotifier = taskRealtimeNotifier;
    }

    @GetMapping
    public List<Task> listTasks(
            @RequestAttribute("currentUserId") Long userId,
            @RequestParam(required = false) String status) {
        String normalizedStatus = status == null || status.isBlank()
                ? null
                : normalizeStatus(status);
        return taskRepository.findAll(userId, normalizedStatus);
    }

    @GetMapping("/stats")
    public TaskStats getStats(
            @RequestAttribute("currentUserId") Long userId) {
        return taskStatsService.getStats(userId);
    }

    @GetMapping("/{id}")
    public Task getTask(
            @PathVariable long id,
            @RequestAttribute("currentUserId") Long userId) {
        return findTaskOrThrow(id, userId);
    }

    @PatchMapping("/{id}/status")
    public Task updateTaskStatus(
            @PathVariable long id,
            @RequestAttribute("currentUserId") Long userId,
            @RequestBody UpdateTaskStatusRequest request) {
        String status = normalizeStatus(request.getStatus());

        boolean updated = taskRepository.updateStatus(id, userId, status);
        if (!updated) {
            throw taskNotFound();
        }
        Task task = findTaskOrThrow(id, userId);
        taskStatsService.evict(userId);
        taskRealtimeNotifier.taskStatusUpdated(userId, task);
        return task;
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteTask(
            @PathVariable long id,
            @RequestAttribute("currentUserId") Long userId) {
        Task task = findTaskOrThrow(id, userId);
        boolean deleted = taskRepository.deleteById(id, userId);
        if (!deleted) {
            throw taskNotFound();
        }
        taskStatsService.evict(userId);
        taskRealtimeNotifier.taskDeleted(userId, task);
        return ResponseEntity.noContent().build();
    }

    @PostMapping
    public Task createTask(
            @RequestBody CreateTaskRequest request,
            @RequestAttribute("currentUserId") Long userId) {
        if (request.getTitle() == null || request.getTitle().isBlank()) {
            throw new IllegalArgumentException("任务标题不能为空");
        }

        String title = request.getTitle().trim();
        if (title.codePointCount(0, title.length()) > MAX_TITLE_LENGTH) {
            throw new IllegalArgumentException("任务标题不能超过 200 个字符");
        }

        String priority = request.getPriority();
        if (priority == null
                || (!priority.equals("HIGH")
                        && !priority.equals("NORMAL")
                        && !priority.equals("LOW"))) {
            throw new IllegalArgumentException("优先级只能是 HIGH、NORMAL 或 LOW");
        }

        Task task = taskRepository.save(userId, title, priority);
        taskStatsService.evict(userId);
        taskRealtimeNotifier.taskCreated(userId, task);
        return task;
    }

    private Task findTaskOrThrow(long id, long userId) {
        return taskRepository.findById(id, userId).orElseThrow(this::taskNotFound);
    }

    private ResponseStatusException taskNotFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "任务不存在");
    }

    private String normalizeStatus(String status) {
        if (status == null) {
            throw new IllegalArgumentException("状态不能为空");
        }
        String normalized = status.trim().toUpperCase(Locale.ROOT);
        if (!ALLOWED_STATUSES.contains(normalized)) {
            throw new IllegalArgumentException("状态只能是 TODO、DOING 或 DONE");
        }
        return normalized;
    }
}
