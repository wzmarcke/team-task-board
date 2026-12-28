package com.example.taskboard.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.server.ResponseStatusException;

import com.example.taskboard.dto.CreateTaskRequest;
import com.example.taskboard.dto.UpdateTaskStatusRequest;
import com.example.taskboard.model.Task;
import com.example.taskboard.model.TaskStats;
import com.example.taskboard.repository.TaskRepository;
import com.example.taskboard.service.TaskRealtimeNotifier;
import com.example.taskboard.service.TaskStatsService;

@ExtendWith(MockitoExtension.class)
class TaskControllerTest {

    @Mock
    private TaskRepository taskRepository;

    @Mock
    private TaskStatsService taskStatsService;

    @Mock
    private TaskRealtimeNotifier taskRealtimeNotifier;

    private TaskController taskController;

    @BeforeEach
    void setUp() {
        taskController = new TaskController(
                taskRepository,
                taskStatsService,
                taskRealtimeNotifier);
    }

    @Test
    void createTaskTrimsTitleThenEvictsStatsAndNotifiesOwner() {
        Task saved = new Task(41L, 7L, "完成周报", "HIGH", "TODO");
        when(taskRepository.save(7L, "完成周报", "HIGH")).thenReturn(saved);

        Task result = taskController.createTask(createRequest("  完成周报  ", "HIGH"), 7L);

        assertThat(result).isSameAs(saved);
        verify(taskStatsService).evict(7L);
        verify(taskRealtimeNotifier).taskCreated(7L, saved);
    }

    @Test
    void createTaskAcceptsTitleAtTwoHundredCodePoints() {
        String title = "😀".repeat(200);
        Task saved = new Task(42L, 7L, title, "NORMAL", "TODO");
        when(taskRepository.save(7L, title, "NORMAL")).thenReturn(saved);

        Task result = taskController.createTask(createRequest(title, "NORMAL"), 7L);

        assertThat(result).isSameAs(saved);
        verify(taskRepository).save(7L, title, "NORMAL");
    }

    @Test
    void createTaskRejectsTitleLongerThanDatabaseLimit() {
        CreateTaskRequest request = createRequest("任".repeat(201), "NORMAL");

        assertThatThrownBy(() -> taskController.createTask(request, 7L))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("任务标题不能超过 200 个字符");
        verifyNoInteractions(taskRepository, taskStatsService, taskRealtimeNotifier);
    }

    @Test
    void createTaskRejectsBlankTitle() {
        CreateTaskRequest request = createRequest("   ", "NORMAL");

        assertThatThrownBy(() -> taskController.createTask(request, 7L))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("任务标题不能为空");
        verifyNoInteractions(taskRepository, taskStatsService, taskRealtimeNotifier);
    }

    @Test
    void createTaskRejectsUnsupportedPriority() {
        CreateTaskRequest request = createRequest("写测试", "URGENT");

        assertThatThrownBy(() -> taskController.createTask(request, 7L))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("优先级只能是 HIGH、NORMAL 或 LOW");
        verifyNoInteractions(taskRepository, taskStatsService, taskRealtimeNotifier);
    }

    @Test
    void updateTaskStatusNormalizesInputThenEvictsAndNotifies() {
        Task updated = new Task(41L, 7L, "写测试", "NORMAL", "DOING");
        when(taskRepository.updateStatus(41L, 7L, "DOING")).thenReturn(true);
        when(taskRepository.findById(41L, 7L)).thenReturn(Optional.of(updated));

        Task result = taskController.updateTaskStatus(41L, 7L, statusRequest("  doing  "));

        assertThat(result).isSameAs(updated);
        verify(taskStatsService).evict(7L);
        verify(taskRealtimeNotifier).taskStatusUpdated(7L, updated);
    }

    @Test
    void updateTaskStatusReturnsNotFoundWithoutSideEffectsWhenTaskIsNotOwned() {
        when(taskRepository.updateStatus(99L, 7L, "DONE")).thenReturn(false);

        assertThatThrownBy(() -> taskController.updateTaskStatus(99L, 7L, statusRequest("DONE")))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        exception -> assertThat(exception.getStatusCode())
                                .isEqualTo(HttpStatus.NOT_FOUND));
        verify(taskStatsService, never()).evict(anyLong());
        verifyNoInteractions(taskRealtimeNotifier);
    }

    @Test
    void deleteOwnedTaskEvictsStatsAndPublishesDeletedTask() {
        Task existing = new Task(41L, 7L, "写测试", "NORMAL", "TODO");
        when(taskRepository.findById(41L, 7L)).thenReturn(Optional.of(existing));
        when(taskRepository.deleteById(41L, 7L)).thenReturn(true);

        ResponseEntity<Void> response = taskController.deleteTask(41L, 7L);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        verify(taskStatsService).evict(7L);
        verify(taskRealtimeNotifier).taskDeleted(7L, existing);
    }

    @Test
    void deleteTaskOutsideCurrentUsersScopeHasNoWriteOrNotification() {
        when(taskRepository.findById(99L, 7L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> taskController.deleteTask(99L, 7L))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        exception -> assertThat(exception.getStatusCode())
                                .isEqualTo(HttpStatus.NOT_FOUND));
        verify(taskRepository, never()).deleteById(anyLong(), anyLong());
        verify(taskStatsService, never()).evict(anyLong());
        verifyNoInteractions(taskRealtimeNotifier);
    }

    @Test
    void listTasksTreatsBlankStatusAsNoFilterAndNormalizesValidStatus() {
        List<Task> tasks = List.of(new Task(41L, 7L, "写测试", "NORMAL", "DOING"));
        when(taskRepository.findAll(7L, null)).thenReturn(tasks);
        when(taskRepository.findAll(7L, "DOING")).thenReturn(tasks);

        assertThat(taskController.listTasks(7L, "   ")).isSameAs(tasks);
        assertThat(taskController.listTasks(7L, " doing ")).isSameAs(tasks);

        verify(taskRepository).findAll(7L, null);
        verify(taskRepository).findAll(7L, "DOING");
    }

    @Test
    void getStatsUsesCurrentUserId() {
        TaskStats stats = new TaskStats(3L, 1L, 1L, 1L);
        when(taskStatsService.getStats(7L)).thenReturn(stats);

        assertThat(taskController.getStats(7L)).isSameAs(stats);
        verify(taskStatsService).getStats(7L);
    }

    private CreateTaskRequest createRequest(String title, String priority) {
        CreateTaskRequest request = new CreateTaskRequest();
        request.setTitle(title);
        request.setPriority(priority);
        return request;
    }

    private UpdateTaskStatusRequest statusRequest(String status) {
        UpdateTaskStatusRequest request = new UpdateTaskStatusRequest();
        request.setStatus(status);
        return request;
    }
}
