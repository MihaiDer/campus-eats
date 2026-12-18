package com.campuseats.analytics.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import com.campuseats.analytics.dto.StatsResponse;
import com.campuseats.analytics.service.StatsService;

/**
 * Internal endpoint, reachable only on the Docker network. The api-gateway exposes it as
 * GET /api/stats (JWT required).
 */
@RestController
public class StatsController {

    private final StatsService statsService;

    public StatsController(StatsService statsService) {
        this.statsService = statsService;
    }

    @GetMapping("/stats")
    public StatsResponse getStats() {
        return statsService.getStats();
    }
}
