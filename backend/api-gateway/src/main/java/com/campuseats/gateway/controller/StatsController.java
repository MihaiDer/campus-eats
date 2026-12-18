package com.campuseats.gateway.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import com.campuseats.gateway.client.AnalyticsClient;
import com.campuseats.gateway.dto.StatsResponse;

/**
 * GET /api/stats. Requires a valid JWT like every route except register, login and health
 * (SecurityConfig). If analytics-service is down, the client gets 503 (DownstreamExceptionHandler).
 */
@RestController
public class StatsController {

    private final AnalyticsClient analyticsClient;

    public StatsController(AnalyticsClient analyticsClient) {
        this.analyticsClient = analyticsClient;
    }

    @GetMapping("/api/stats")
    public StatsResponse getStats() {
        return analyticsClient.getStats();
    }
}
