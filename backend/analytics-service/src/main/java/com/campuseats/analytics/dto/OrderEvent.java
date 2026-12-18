package com.campuseats.analytics.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * An event read from the Kafka topic "order-events" (docs/PLAN.md section 5.2).
 * One shape for both event types: order.created has items and total,
 * order.status-changed has oldStatus.
 */
public record OrderEvent(UUID eventId, String eventType, Long orderId, Long userId,
                         OrderStatus oldStatus, OrderStatus status,
                         List<Item> items, BigDecimal total, Instant occurredAt) {

    public static final String ORDER_CREATED = "order.created";
    public static final String ORDER_STATUS_CHANGED = "order.status-changed";

    public record Item(Long menuItemId, String name, Integer quantity, BigDecimal unitPrice) {
    }
}
