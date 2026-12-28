package com.example.taskboard.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

import com.example.taskboard.dto.LoginRequest;
import com.example.taskboard.dto.LoginResponse;
import com.example.taskboard.dto.RegisterRequest;
import com.example.taskboard.model.User;
import com.example.taskboard.model.UserAccount;
import com.example.taskboard.repository.UserRepository;
import com.example.taskboard.service.TaskRealtimeNotifier;
import com.example.taskboard.service.TokenService;

@ExtendWith(MockitoExtension.class)
class AuthControllerTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private TokenService tokenService;

    @Mock
    private TaskRealtimeNotifier taskRealtimeNotifier;

    private AuthController authController;

    @BeforeEach
    void setUp() {
        authController = new AuthController(userRepository, tokenService, taskRealtimeNotifier);
    }

    @Test
    void registerNormalizesUsernameAndStoresOnlyBcryptHash() {
        User saved = new User(1L, "alice_01");
        when(userRepository.save(eq("alice_01"), anyString())).thenReturn(saved);

        ResponseEntity<User> response = authController.register(
                registerRequest("  Alice_01  ", "Secret123!"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(response.getBody()).isSameAs(saved);
        ArgumentCaptor<String> hashCaptor = ArgumentCaptor.forClass(String.class);
        verify(userRepository).save(eq("alice_01"), hashCaptor.capture());
        String storedHash = hashCaptor.getValue();
        assertThat(storedHash).isNotEqualTo("Secret123!");
        assertThat(new BCryptPasswordEncoder().matches("Secret123!", storedHash)).isTrue();
    }

    @Test
    void registerRejectsInvalidUsernameBeforeWritingDatabase() {
        assertThatThrownBy(() -> authController.register(registerRequest("bad-name", "Secret123!")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("用户名需为 3 到 20 位字母、数字或下划线");
        verifyNoInteractions(userRepository);
    }

    @Test
    void registerRejectsShortPasswordBeforeWritingDatabase() {
        assertThatThrownBy(() -> authController.register(registerRequest("alice_01", "short")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("密码至少需要 8 个字符");
        verifyNoInteractions(userRepository);
    }

    @Test
    void registerRejectsPasswordLongerThanBcryptByteLimit() {
        String password = "密".repeat(25);

        assertThatThrownBy(() -> authController.register(registerRequest("alice_01", password)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("密码过长");
        verifyNoInteractions(userRepository);
    }

    @Test
    void loginReturnsTokenOnlyAfterPasswordMatches() {
        String hash = new BCryptPasswordEncoder().encode("Secret123!");
        when(userRepository.findAccountByUsername("alice_01"))
                .thenReturn(Optional.of(new UserAccount(1L, "alice_01", hash)));
        when(tokenService.createToken(1L)).thenReturn("issued-token");
        when(tokenService.getExpiresInSeconds()).thenReturn(43200L);

        LoginResponse response = authController.login(loginRequest(" Alice_01 ", "Secret123!"));

        assertThat(response.token()).isEqualTo("issued-token");
        assertThat(response.tokenType()).isEqualTo("Bearer");
        assertThat(response.expiresInSeconds()).isEqualTo(43200L);
        assertThat(response.user()).isEqualTo(new User(1L, "alice_01"));
        verify(tokenService).createToken(1L);
    }

    @Test
    void loginRejectsWrongPasswordWithoutIssuingToken() {
        String hash = new BCryptPasswordEncoder().encode("Secret123!");
        when(userRepository.findAccountByUsername("alice_01"))
                .thenReturn(Optional.of(new UserAccount(1L, "alice_01", hash)));

        assertThatThrownBy(() -> authController.login(loginRequest("alice_01", "WrongPass1!")))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        exception -> assertThat(exception.getStatusCode())
                                .isEqualTo(HttpStatus.UNAUTHORIZED));
        verify(tokenService, never()).createToken(anyLong());
    }

    @Test
    void logoutRevokesTokenThenDisconnectsItsWebSocketSessions() {
        ResponseEntity<Void> response = authController.logout("token-to-revoke");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        InOrder order = inOrder(tokenService, taskRealtimeNotifier);
        order.verify(tokenService).revokeToken("token-to-revoke");
        order.verify(taskRealtimeNotifier).disconnectToken("token-to-revoke");
    }

    private RegisterRequest registerRequest(String username, String password) {
        RegisterRequest request = new RegisterRequest();
        request.setUsername(username);
        request.setPassword(password);
        return request;
    }

    private LoginRequest loginRequest(String username, String password) {
        LoginRequest request = new LoginRequest();
        request.setUsername(username);
        request.setPassword(password);
        return request;
    }
}
