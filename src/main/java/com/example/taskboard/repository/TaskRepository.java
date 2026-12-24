package com.example.taskboard.repository;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

import com.example.taskboard.model.Task;

@Repository
public class TaskRepository {

    private static final RowMapper<Task> TASK_ROW_MAPPER = (resultSet, rowNumber) ->
            new Task(
                    resultSet.getLong("id"),
                    resultSet.getString("title"),
                    resultSet.getString("priority"),
                    resultSet.getString("status"));

    private final JdbcTemplate jdbcTemplate;

    public TaskRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public Task save(String title, String priority) {
        KeyHolder keyHolder = new GeneratedKeyHolder();

        jdbcTemplate.update(connection -> {
            PreparedStatement statement = connection.prepareStatement(
                    "INSERT INTO tasks (title, priority, status) VALUES (?, ?, ?)",
                    Statement.RETURN_GENERATED_KEYS);
            statement.setString(1, title);
            statement.setString(2, priority);
            statement.setString(3, "TODO");
            return statement;
        }, keyHolder);

        Number generatedId = keyHolder.getKey();
        if (generatedId == null) {
            throw new IllegalStateException("数据库没有返回新任务编号");
        }

        return new Task(generatedId.longValue(), title, priority, "TODO");
    }

    public List<Task> findAll() {
        return jdbcTemplate.query(
                "SELECT id, title, priority, status FROM tasks ORDER BY id DESC",
                TASK_ROW_MAPPER);
    }

    public Optional<Task> findById(long id) {
        List<Task> tasks = jdbcTemplate.query(
                "SELECT id, title, priority, status FROM tasks WHERE id = ?",
                TASK_ROW_MAPPER,
                id);
        return tasks.stream().findFirst();
    }

    public boolean updateStatus(long id, String status) {
        int affectedRows = jdbcTemplate.update(
                "UPDATE tasks SET status = ? WHERE id = ?",
                status,
                id);
        return affectedRows > 0;
    }

    public boolean deleteById(long id) {
        int affectedRows = jdbcTemplate.update(
                "DELETE FROM tasks WHERE id = ?",
                id);
        return affectedRows > 0;
    }
}
