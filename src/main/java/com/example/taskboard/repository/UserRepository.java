package com.example.taskboard.repository;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.Optional;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

import com.example.taskboard.model.User;
import com.example.taskboard.model.UserAccount;

@Repository
public class UserRepository {

    private static final RowMapper<UserAccount> ACCOUNT_ROW_MAPPER = (resultSet, rowNumber) ->
            new UserAccount(
                    resultSet.getLong("id"),
                    resultSet.getString("username"),
                    resultSet.getString("password_hash"));

    private final JdbcTemplate jdbcTemplate;

    public UserRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public User save(String username, String passwordHash) {
        KeyHolder keyHolder = new GeneratedKeyHolder();

        jdbcTemplate.update(connection -> {
            PreparedStatement statement = connection.prepareStatement(
                    "INSERT INTO users (username, password_hash) VALUES (?, ?)",
                    Statement.RETURN_GENERATED_KEYS);
            statement.setString(1, username);
            statement.setString(2, passwordHash);
            return statement;
        }, keyHolder);

        Number generatedId = keyHolder.getKey();
        if (generatedId == null) {
            throw new IllegalStateException("数据库没有返回新用户编号");
        }

        return new User(generatedId.longValue(), username);
    }

    public Optional<UserAccount> findAccountByUsername(String username) {
        return jdbcTemplate.query(
                "SELECT id, username, password_hash FROM users WHERE username = ?",
                ACCOUNT_ROW_MAPPER,
                username).stream().findFirst();
    }

    public Optional<User> findById(long id) {
        return jdbcTemplate.query(
                "SELECT id, username FROM users WHERE id = ?",
                (resultSet, rowNumber) ->
                        new User(resultSet.getLong("id"), resultSet.getString("username")),
                id).stream().findFirst();
    }
}
