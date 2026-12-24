package com.example.taskboard.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class HelloController {

    @GetMapping("/hello")
    public String hello() {
        return "Hello, Spring Boot!";
    }
    @GetMapping("/world")
    public String world() {
        return "Hello, World!";
    }
    @GetMapping("/Christmas_tree")
    public String christmasTree() {
        return "Hello, Christmas Tree!";
    }
}
