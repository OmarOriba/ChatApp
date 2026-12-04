package com.example.chatapp.controller;

import com.example.chatapp.service.StatsService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** GET /stats -> JSON with the live numbers (owner: Member 4). The page static/stats.html reads it. */
@RestController
public class StatsController {

    private final StatsService stats;

    // Spring "injects" the one StatsService bean here (dependency injection).
    public StatsController(StatsService stats) {
        this.stats = stats;
    }

    @GetMapping("/stats")
    public Map<String, Object> stats() {
        return stats.snapshot();
    }
}
