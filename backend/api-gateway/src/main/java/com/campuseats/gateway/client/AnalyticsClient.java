package com.campuseats.gateway.client;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import com.campuseats.gateway.dto.StatsResponse;

/**
 * HTTP client for analytics-service. The statistics are the same for every user, so no identity
 * headers are sent.
 */
@Component
public class AnalyticsClient {

    private final RestClient restClient;

    public AnalyticsClient(@Qualifier("analyticsRestClient") RestClient restClient) {
        this.restClient = restClient;
    }

    public StatsResponse getStats() {
        return restClient.get().uri("/stats")
                .retrieve()
                .body(StatsResponse.class);
    }
}
