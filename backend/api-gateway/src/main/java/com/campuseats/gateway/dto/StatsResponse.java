package com.campuseats.gateway.dto;

import java.util.List;
import java.util.Map;

/** Statistics from analytics-service: {totalOrders, ordersByStatus, popularItems (top 5)}. */
public record StatsResponse(long totalOrders, Map<String, Long> ordersByStatus, List<PopularItem> popularItems) {

    public record PopularItem(String name, long quantity) {
    }
}
