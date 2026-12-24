package com.example.taskboard.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.example.taskboard.dto.CreateTaskRequest;
import com.example.taskboard.dto.UpdateTaskStatusRequest;
import com.example.taskboard.model.Task;
import com.example.taskboard.repository.TaskRepository;

@RestController
@RequestMapping("/api/tasks")
public class TaskController {

    private final TaskRepository taskRepository;

    public TaskController(TaskRepository taskRepository) {
        this.taskRepository = taskRepository;
    }

    @GetMapping
    public List<Task> listTasks() {
        return taskRepository.findAll();
    }

    @GetMapping("/{id}")
    public Task getTask(@PathVariable long id) {
        return findTaskOrThrow(id);
    }

    @PatchMapping("/{id}/status")
    public Task updateTaskStatus(
            @PathVariable long id,
            @RequestBody UpdateTaskStatusRequest request) {
        String status = request.getStatus();
        if (status == null
                || (!status.equals("TODO")
                        && !status.equals("DOING")
                        && !status.equals("DONE"))) {
            throw new IllegalArgumentException("状态只能是 TODO、DOING 或 DONE");
        }

        boolean updated = taskRepository.updateStatus(id, status);
        if (!updated) {
            throw taskNotFound();
        }
        return findTaskOrThrow(id);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteTask(@PathVariable long id) {
        boolean deleted = taskRepository.deleteById(id);
        if (!deleted) {
            throw taskNotFound();
        }
        return ResponseEntity.noContent().build();
    }

    @PostMapping
    public Task createTask(@RequestBody CreateTaskRequest request) {
        if (request.getTitle() == null || request.getTitle().isBlank()) {
            throw new IllegalArgumentException("任务标题不能为空");
        }

        String priority = request.getPriority();
        if (priority == null
                || (!priority.equals("HIGH")
                        && !priority.equals("NORMAL")
                        && !priority.equals("LOW"))) {
            throw new IllegalArgumentException("优先级只能是 HIGH、NORMAL 或 LOW");
        }

        String title = request.getTitle().trim();
        return taskRepository.save(title, priority);
    }

    private Task findTaskOrThrow(long id) {
        return taskRepository.findById(id).orElseThrow(this::taskNotFound);
    }

    private ResponseStatusException taskNotFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "任务不存在");
    }
}
