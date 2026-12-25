package com.example.taskboard.controller;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.example.taskboard.dto.RegisterRequest;
import com.example.taskboard.dto.LoginRequest;
import com.example.taskboard.dto.LoginResponse;
import com.example.taskboard.model.User;
import com.example.taskboard.model.UserAccount;
import com.example.taskboard.repository.UserRepository;
import com.example.taskboard.service.TaskRealtimeNotifier;
import com.example.taskboard.service.TokenService;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final UserRepository userRepository;
    private final TokenService tokenService;
    private final TaskRealtimeNotifier taskRealtimeNotifier;
    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    public AuthController(
            UserRepository userRepository,
            TokenService tokenService,
            TaskRealtimeNotifier taskRealtimeNotifier) {
        this.userRepository = userRepository;
        this.tokenService = tokenService;
        this.taskRealtimeNotifier = taskRealtimeNotifier;
    }

    @PostMapping("/register")
    public ResponseEntity<User> register(@RequestBody RegisterRequest request) {
        if (request.getUsername() == null) {
            throw new IllegalArgumentException("用户名不能为空");
        }

        String username = request.getUsername().trim().toLowerCase(Locale.ROOT);
        if (!username.matches("[a-z0-9_]{3,20}")) {
            throw new IllegalArgumentException("用户名需为 3 到 20 位字母、数字或下划线");
        }

        String password = request.getPassword();
        if (password == null || password.length() < 8) {
            throw new IllegalArgumentException("密码至少需要 8 个字符");
        }
        if (password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new IllegalArgumentException("密码过长");
        }

        String passwordHash = passwordEncoder.encode(password);
        User user = userRepository.save(username, passwordHash);
        return ResponseEntity.status(HttpStatus.CREATED).body(user);
    }

    @PostMapping("/login")
    public LoginResponse login(@RequestBody LoginRequest request) {
        if (request.getUsername() == null || request.getPassword() == null) {
            throw invalidCredentials();
        }

        String username = request.getUsername().trim().toLowerCase(Locale.ROOT);
        UserAccount account = userRepository.findAccountByUsername(username)
                .orElseThrow(this::invalidCredentials);

        if (!passwordEncoder.matches(request.getPassword(), account.passwordHash())) {
            throw invalidCredentials();
        }

        String token = tokenService.createToken(account.id());
        User user = new User(account.id(), account.username());
        return new LoginResponse(token, "Bearer", tokenService.getExpiresInSeconds(), user);
    }

    private ResponseStatusException invalidCredentials() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED, "用户名或密码错误");
    }

    @GetMapping("/me")
    public User currentUser(@RequestAttribute("currentUserId") Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(this::invalidCredentials);
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(
            @RequestAttribute("currentToken") String token) {
        tokenService.revokeToken(token);
        taskRealtimeNotifier.disconnectToken(token);
        return ResponseEntity.noContent().build();
    }
}
