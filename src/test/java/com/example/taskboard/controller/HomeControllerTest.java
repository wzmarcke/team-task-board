package com.example.taskboard.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

class HomeControllerTest {

    private final HomeController homeController = new HomeController();

    @Test
    void rootRedirectsBrowserToWebSocketTestPage() {
        ResponseEntity<Void> response = homeController.home();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FOUND);
        assertThat(response.getHeaders().getLocation()).isEqualTo(URI.create("/ws-test.html"));
    }
}
