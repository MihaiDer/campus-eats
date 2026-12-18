package com.campuseats.analytics.dto;

import java.util.List;
import java.util.Map;

/**
 * GET /stats. ordersByStatus always contains PENDING, PREPARING and READY (0 if none).
 */
public record StatsResponse(long totalOrders, Map<OrderStatus, Long> ordersByStatus,
                            List<PopularItem> popularItems) {

    public record PopularItem(String name, long quantity) {
    }
}
