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
import com.example.taskboard.model.TaskStats;

@Repository
public class TaskRepository {

    private static final RowMapper<Task> TASK_ROW_MAPPER = (resultSet, rowNumber) ->
            new Task(
                    resultSet.getLong("id"),
                    resultSet.getLong("user_id"),
                    resultSet.getString("title"),
                    resultSet.getString("priority"),
                    resultSet.getString("status"));

    private final JdbcTemplate jdbcTemplate;

    public TaskRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public Task save(long userId, String title, String priority) {
        KeyHolder keyHolder = new GeneratedKeyHolder();

        jdbcTemplate.update(connection -> {
            PreparedStatement statement = connection.prepareStatement(
                    "INSERT INTO tasks (user_id, title, priority, status) VALUES (?, ?, ?, ?)",
                    Statement.RETURN_GENERATED_KEYS);
            statement.setLong(1, userId);
            statement.setString(2, title);
            statement.setString(3, priority);
            statement.setString(4, "TODO");
            return statement;
        }, keyHolder);

        Number generatedId = keyHolder.getKey();
        if (generatedId == null) {
            throw new IllegalStateException("数据库没有返回新任务编号");
        }

        return new Task(generatedId.longValue(), userId, title, priority, "TODO");
    }

    public List<Task> findAll(long userId, String status) {
        if (status != null) {
            return jdbcTemplate.query(
                    "SELECT id, user_id, title, priority, status FROM tasks "
                            + "WHERE user_id = ? AND status = ? ORDER BY id DESC",
                    TASK_ROW_MAPPER,
                    userId,
                    status);
        }
        return jdbcTemplate.query(
                "SELECT id, user_id, title, priority, status FROM tasks "
                        + "WHERE user_id = ? ORDER BY id DESC",
                TASK_ROW_MAPPER,
                userId);
    }

    public Optional<Task> findById(long id, long userId) {
        List<Task> tasks = jdbcTemplate.query(
                "SELECT id, user_id, title, priority, status FROM tasks "
                        + "WHERE id = ? AND user_id = ?",
                TASK_ROW_MAPPER,
                id,
                userId);
        return tasks.stream().findFirst();
    }

    public boolean updateStatus(long id, long userId, String status) {
        int affectedRows = jdbcTemplate.update(
                "UPDATE tasks SET status = ? WHERE id = ? AND user_id = ?",
                status,
                id,
                userId);
        return affectedRows > 0;
    }

    public boolean deleteById(long id, long userId) {
        int affectedRows = jdbcTemplate.update(
                "DELETE FROM tasks WHERE id = ? AND user_id = ?",
                id,
                userId);
        return affectedRows > 0;
    }

    public TaskStats countByStatus(long userId) {
        String sql = "SELECT COUNT(*) AS total, "
                + "COALESCE(SUM(CASE WHEN status = 'TODO' THEN 1 ELSE 0 END), 0) AS todo, "
                + "COALESCE(SUM(CASE WHEN status = 'DOING' THEN 1 ELSE 0 END), 0) AS doing, "
                + "COALESCE(SUM(CASE WHEN status = 'DONE' THEN 1 ELSE 0 END), 0) AS done "
                + "FROM tasks WHERE user_id = ?";
        return jdbcTemplate.queryForObject(
                sql,
                (resultSet, rowNumber) -> new TaskStats(
                        resultSet.getLong("total"),
                        resultSet.getLong("todo"),
                        resultSet.getLong("doing"),
                        resultSet.getLong("done")),
                userId);
    }
}
