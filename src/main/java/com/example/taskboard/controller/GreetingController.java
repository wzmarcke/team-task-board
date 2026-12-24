package com.example.taskboard.controller;

import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class GreetingController {

    @GetMapping("/greet")
    public Map<String, String> greet(
            @RequestParam(defaultValue = "同学") String name) {
        return Map.of("message", "你好，" + name + "！");
    }
}
