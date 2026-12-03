package com.chatz.adapter.in.web;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class HealthController {
    @GetMapping("/")
    public HealthResponse health() {
        return new HealthResponse("chatZ", "ok", "chatZ rodando 🚀", "0.1.0");
    }

    public record HealthResponse(String app, String status, String message, String version) {
    }
}
